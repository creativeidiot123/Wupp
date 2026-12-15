mod incoming;
mod jni_api;
mod policy;

use incoming::Incoming;
use policy::{Events, Policy};
use std::path::Path;
use std::sync::Arc;
use std::sync::atomic::{AtomicI64, Ordering};
use std::time::Duration;
use tokio::sync::Mutex;
use tokio::time::timeout;
use whatsapp_rust::DeregistrationOutcome;
use whatsapp_rust::bot::{Bot, BotHandle};
use whatsapp_rust::prelude::MessageBuilderExt;
use whatsapp_rust::send::{SendOptions, SendRequest};
use whatsapp_rust::store::{SqliteDatabase, SqliteDatabaseConfig};
use whatsapp_rust::wacore::types::message_ref::MessageId;
use whatsapp_rust::wacore_binary::{Jid, JidExt};
use whatsapp_rust::waproto::whatsapp::Message;

trait Sink: Send + Sync + 'static {
    fn state(&self, code: i32, deadline: i64, data: &str);
    fn commit(&self, batch: &[u8]) -> bool;
}

enum Driver {
    Ready(Bot),
    Running(BotHandle),
}

impl Driver {
    async fn stop(self, unlink: bool) -> Result<bool, ()> {
        let client = match &self {
            Self::Ready(bot) => bot.client(),
            Self::Running(run) => run.client(),
        };
        let release = client.store_release();
        let (clean, confirmed) = if unlink {
            let report = client.logout().await;
            match self {
                Self::Running(run) => {
                    let _ = run.await;
                }
                Self::Ready(bot) => drop(bot),
            }
            (
                report.shutdown.is_clean(),
                matches!(report.deregistration, DeregistrationOutcome::Confirmed),
            )
        } else {
            let clean = match self {
                Self::Running(run) => run.shutdown().await.is_clean(),
                Self::Ready(bot) => bot.client().shutdown().await.is_clean(),
            };
            (clean, false)
        };
        drop(client);
        release.wait().await;
        if clean { Ok(confirmed) } else { Err(()) }
    }
}

struct Session {
    handle: i64,
    driver: Driver,
    policy: Arc<Policy>,
    drain: tokio::task::JoinHandle<()>,
}

#[derive(Default)]
enum Slot {
    #[default]
    Free,
    Active(Box<Session>),
    Quarantined,
}

static SLOTS: [Mutex<Slot>; 4] = [const { Mutex::const_new(Slot::Free) }; 4];
static GENERATION: AtomicI64 = AtomicI64::new(1);

fn slot(index: i32) -> Result<&'static Mutex<Slot>, ()> {
    SLOTS.get(usize::try_from(index).map_err(|_| ())?).ok_or(())
}

async fn open(index: i32, root: &Path, sink: Arc<dyn Sink>) -> Result<i64, ()> {
    let mut slot = slot(index)?.lock().await;
    if !matches!(*slot, Slot::Free) || !root.is_absolute() {
        return Err(());
    }
    let handle = GENERATION
        .try_update(Ordering::Relaxed, Ordering::Relaxed, |n| n.checked_add(1))
        .map_err(|_| ())?;
    let dir = root.join(format!("web-{index}"));
    std::fs::create_dir_all(&dir).map_err(|_| ())?;
    let policy = Policy::load(dir.join("blocked"), sink.clone())?;
    if policy.blocked() {
        return Err(());
    }
    let path = dir.join("session.db");
    let db = SqliteDatabase::open(
        path.to_str().ok_or(())?,
        SqliteDatabaseConfig::default().with_read_pool_size(1),
    )
    .await
    .map_err(|_| ())?;
    let (incoming, drain) = Incoming::start(sink.clone());
    let result = Bot::builder()
        .with_backend(db.store(1))
        .with_connect_admission_arc(policy.clone())
        .with_inbound_durability_hook(incoming)
        .with_event_handler(Events(policy.clone()))
        .build()
        .await;
    let Ok(bot) = result else {
        drain.abort();
        let _ = drain.await;
        return Err(());
    };
    let snapshot = bot.client().persistence_manager().get_device_snapshot();
    let restored = snapshot.pn.is_some() || snapshot.lid.is_some();
    // A slot can be reused. Bind the local outbox to this linked device's
    // persistent identity, without exposing keys or phone numbers to Room.
    let owner = ring::digest::digest(
        &ring::digest::SHA256,
        snapshot.identity_key.public_key.public_key_bytes(),
    );
    let owner: String = owner.as_ref().iter().map(|b| format!("{b:02x}")).collect();
    sink.state(i32::from(restored), 0, &owner);
    *slot = Slot::Active(Box::new(Session {
        handle,
        driver: Driver::Ready(bot),
        policy,
        drain,
    }));
    Ok(handle)
}

impl Slot {
    fn active(&self, handle: i64) -> Result<&Session, ()> {
        match self {
            Self::Active(session) if session.handle == handle => Ok(session),
            _ => Err(()),
        }
    }

    fn take(&mut self, handle: i64) -> Result<Box<Session>, ()> {
        self.active(handle)?;
        let Self::Active(session) = std::mem::replace(self, Self::Quarantined) else {
            return Err(());
        };
        Ok(session)
    }

    fn start(&mut self, handle: i64) -> Result<(), ()> {
        if self.active(handle)?.policy.blocked() {
            return Err(());
        }
        let mut session = self.take(handle)?;
        if let Driver::Ready(bot) = session.driver {
            session.driver = Driver::Running(bot.spawn());
        }
        *self = Self::Active(session);
        Ok(())
    }

    async fn close(&mut self, handle: i64, unlink: bool) -> Result<i32, ()> {
        let session = self.take(handle)?;
        let recorded = !unlink || session.policy.restrict(None);
        // Shutdown can wait on SDK flushes. Never reassign a store after an
        // incomplete shutdown or leave its batch worker waiting for new input.
        let Session {
            driver, mut drain, ..
        } = *session;
        let shutdown = async {
            let confirmed = driver.stop(unlink).await?;
            (&mut drain).await.map_err(|_| ())?;
            Ok::<_, ()>(confirmed)
        };
        let Ok(Ok(confirmed)) = timeout(Duration::from_secs(30), shutdown).await else {
            drain.abort();
            return Err(());
        };
        if !recorded {
            return Err(());
        }
        *self = Slot::Free;
        Ok(if !unlink || confirmed { 1 } else { 2 })
    }

    async fn send(&self, handle: i64, chat: &str, id: &str, text: &str) -> Result<i32, ()> {
        let session = self.active(handle)?;
        let Driver::Running(run) = &session.driver else {
            return Err(());
        };
        let client = run.client();
        if session.policy.blocked()
            || !client.is_logged_in()
            || !client.is_socket_connected()
            || text.trim().is_empty()
            || text.len() > 65536
        {
            return Err(());
        }
        let to: Jid = chat.parse().map_err(|_| ())?;
        if !(to.is_pn() || to.is_lid() || to.is_group()) || to.to_string() != chat {
            return Err(());
        }
        let options = SendOptions::default().with_message_id(MessageId::new(id).map_err(|_| ())?);
        let request = SendRequest::new(&to, Message::text(text)).with_options(options);
        // After dispatch a failure or timeout cannot prove the server rejected the write.
        match timeout(Duration::from_secs(30), client.send(request)).await {
            Ok(Ok(result)) if result.message_id == id => Ok(1),
            _ => Ok(2),
        }
    }
}

#[cfg(test)]
mod tests;
