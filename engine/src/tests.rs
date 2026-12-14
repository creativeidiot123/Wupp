use super::*;
use std::fs;
use std::sync::atomic::AtomicUsize;

use whatsapp_rust::ConnectAdmission;

#[derive(Default)]
struct Recorder(AtomicUsize);

impl Sink for Recorder {
    fn state(&self, _: i32, _: i64, _: &str) {
        self.0.fetch_add(1, Ordering::Relaxed);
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
    assert!(make(0).await.is_err());
    assert_eq!(close(1, b, false).await, Ok(1));
    let fresh = make(1).await.unwrap();
    assert_ne!(fresh, b);
    assert!(close(1, b, true).await.is_err());
    assert_eq!(close(1, fresh, false).await, Ok(1));
    assert_eq!(close(2, c, false).await, Ok(1));
    assert_eq!(close(3, d, false).await, Ok(1));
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
    assert!(!load("b").blocked());
    fs::write(dir.join("b.tmp"), "partial").unwrap();
    assert!(Policy::load(dir.join("b"), sink.clone()).is_err());
    fs::write(dir.join("a"), "1").unwrap();
    assert!(!load("a").blocked());
    fs::write(dir.join("a"), "bad").unwrap();
    assert!(Policy::load(dir.join("a"), sink).is_err());
    fs::remove_dir_all(dir).unwrap();
}
