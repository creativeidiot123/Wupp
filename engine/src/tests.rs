use super::*;
use std::fs;
use std::sync::atomic::AtomicUsize;

use whatsapp_rust::ConnectAdmission;

#[derive(Default)]
struct Recorder(AtomicUsize, AtomicUsize);

impl Sink for Recorder {
    fn state(&self, code: i32, _: i64, _: &str) {
        self.0.fetch_add(1, Ordering::Relaxed);
        self.1.store(code as usize, Ordering::Relaxed);
    }
    fn commit(&self, _: &[u8]) -> bool {
        true
    }
}

fn root(name: &str) -> std::path::PathBuf {
    let dir = std::env::temp_dir().join(format!("web-{name}-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    dir
}

#[tokio::test]
async fn four_offline_web_clients_never_share_a_session() {
    let dir = root("isolation");
    let sink = Arc::new(Recorder::default());
    let make = |i| open(i, &dir, sink.clone());
    assert!(make(-1).await.is_err());
    assert!(make(4).await.is_err());
    let (a, b) = tokio::join!(make(0), make(1));
    let (a, b) = (a.unwrap(), b.unwrap());
    assert!(make(0).await.is_err());
    assert!(slot(0).unwrap().lock().await.active(b).is_err());
    let (c, d) = tokio::join!(make(2), make(3));
    let (c, d) = (c.unwrap(), d.unwrap());
    assert_eq!(sink.0.load(Ordering::Relaxed), 4);
    for i in 0..4 {
        assert!(dir.join(format!("web-{i}/session.db")).is_file());
    }
    let close = |i, h, unlink| async move { slot(i).unwrap().lock().await.close(h, unlink).await };
    let other = slot(1).unwrap().lock().await;
    assert_eq!(close(0, a, true).await, Ok(2));
    assert!(other.active(b).is_ok());
    drop(other);
    let replaced = make(0).await.unwrap();
    assert_ne!(a, replaced);
    assert!(slot(0).unwrap().lock().await.active(a).is_err());
    assert_eq!(close(0, replaced, false).await, Ok(1));
    assert_eq!(close(1, b, false).await, Ok(1));
    // Exercise the real supervisor without opening a socket. Shutdown must wake
    // the admission gate and release every reference to the store.
    fs::write(
        dir.join("web-1/blocked"),
        (policy::now() + 600_000).to_string(),
    )
    .unwrap();
    let fresh = make(1).await.unwrap();
    assert_ne!(fresh, b);
    assert!(close(1, b, true).await.is_err());
    slot(1).unwrap().lock().await.start(fresh).unwrap();
    assert_eq!(sink.1.load(Ordering::Relaxed), 5);
    assert_eq!(close(1, fresh, false).await, Ok(1));
    assert_eq!(sink.1.load(Ordering::Relaxed), 9);
    let restored = make(1).await.unwrap();
    assert_eq!(close(1, restored, false).await, Ok(1));
    assert_eq!(close(2, c, false).await, Ok(1));
    assert_eq!(close(3, d, false).await, Ok(1));

    // A logged-out store stays closed until it is retired, then the slot links afresh.
    assert!(retire(2, &dir).await.is_err());
    assert!(retire(3, Path::new("relative")).await.is_err());
    fs::write(dir.join("web-3/blocked"), i64::MAX.to_string()).unwrap();
    assert!(blocked_for_good(3, &dir));
    assert!(!blocked_for_good(2, &dir));
    assert!(make(3).await.is_err());
    retire(3, &dir).await.unwrap();
    assert!(!dir.join("web-3").exists());
    let archived = fs::read_dir(&dir)
        .unwrap()
        .filter(|e| {
            let name = e.as_ref().unwrap().file_name();
            name.to_string_lossy().starts_with("web-3.retired-blocked-")
        })
        .count();
    assert_eq!(archived, 1);
    assert!(retire(3, &dir).await.is_err());
    let relinked = make(3).await.unwrap();
    assert!(!blocked_for_good(3, &dir));
    assert_eq!(close(3, relinked, false).await, Ok(1));
    fs::remove_dir_all(dir).unwrap();
}

#[test]
fn only_logouts_retire_a_store_and_unknown_bans_wait() {
    use whatsapp_rust::types::events::{
        ConnectFailure, ConnectFailureReason, Event, EventHandler, TempBanReason, TemporaryBan,
    };
    let dir = root("refusals");
    let sink = Arc::new(Recorder::default());
    let fail = |name: &str, event: Event| {
        let policy = Policy::load(dir.join(name), sink.clone()).unwrap();
        Events(policy.clone()).handle_event(Arc::new(event));
        policy
    };
    let refused = |reason| Event::ConnectFailure(ConnectFailure::builder().reason(reason).build());
    let hour = Duration::from_secs(3600);

    let ban = fail(
        "zero",
        Event::TemporaryBan(Box::new(
            TemporaryBan::builder()
                .code(TempBanReason::BlockedByUsers)
                .expire(Duration::ZERO)
                .build(),
        )),
    );
    assert!(!ban.permanent());
    assert!(ban.recheck() > 23 * hour);
    let unstated = fail("unstated", refused(ConnectFailureReason::TempBanned));
    assert!(!unstated.permanent());
    assert!(unstated.recheck() > 23 * hour);
    for (name, reason) in [
        ("generic", ConnectFailureReason::Generic),
        ("cat", ConnectFailureReason::CatExpired),
        ("unknown", ConnectFailureReason::Unknown(0)),
    ] {
        let policy = fail(name, refused(reason));
        assert!(!policy.permanent());
        assert!(policy.recheck() > hour - Duration::from_secs(60));
        assert!(policy.recheck() <= hour);
    }
    assert!(fail("locked", refused(ConnectFailureReason::AccountLocked)).permanent());
    let retry = fail("busy", refused(ConnectFailureReason::ServiceUnavailable));
    assert!(retry.recheck() <= Duration::from_secs(60));
    fs::remove_dir_all(dir).unwrap();
}

#[test]
fn restriction_survives_reopen_without_spreading_to_other_accounts() {
    let dir = root("limits");
    let sink = Arc::new(Recorder::default());
    let load = |name| Policy::load(dir.join(name), sink.clone()).unwrap();
    let a = load("a");
    assert!(!a.blocked());
    assert!(a.restrict(Some(Duration::from_secs(600))));
    assert!(a.restrict(Some(Duration::from_secs(2))));
    assert!(load("a").recheck() > Duration::from_secs(500));
    assert!(!load("a").permanent());
    let update = load("update");
    use whatsapp_rust::types::events::{ClientOutdated, Event, EventHandler};
    Events(update.clone()).handle_event(Arc::new(Event::ClientOutdated(
        ClientOutdated::builder().build(),
    )));
    assert!(update.blocked());
    assert!(!load("update").blocked());
    assert!(!load("b").blocked());
    fs::write(dir.join("b.tmp"), "partial").unwrap();
    assert!(Policy::load(dir.join("b"), sink.clone()).is_err());
    fs::write(dir.join("a"), "1").unwrap();
    assert!(!load("a").blocked());
    fs::write(dir.join("a"), "bad").unwrap();
    assert!(Policy::load(dir.join("a"), sink).is_err());
    fs::remove_dir_all(dir).unwrap();
}
