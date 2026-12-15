use crate::Sink;
use std::fs;
use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use std::time::{Duration, SystemTime, UNIX_EPOCH};
use whatsapp_rust::ConnectAdmission;
use whatsapp_rust::types::events::{Event, EventHandler};

fn now() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .ok()
        .and_then(|d| d.as_millis().try_into().ok())
        .unwrap_or(0)
}

pub struct Policy {
    file: PathBuf,
    until: Mutex<i64>,
    sink: Arc<dyn Sink>,
}

impl Policy {
    pub fn load(file: PathBuf, sink: Arc<dyn Sink>) -> Result<Arc<Self>, ()> {
        if file.with_extension("tmp").try_exists().map_err(|_| ())? {
            return Err(());
        }
        let until = match fs::read_to_string(&file) {
            Ok(raw) => raw.parse::<i64>().map_err(|_| ())?,
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => 0,
            Err(_) => return Err(()),
        };
        if until < 0 {
            return Err(());
        }
        Ok(Arc::new(Self {
            file,
            until: Mutex::new(until),
            sink,
        }))
    }

    pub fn blocked(&self) -> bool {
        !self.delay().is_zero()
    }

    pub fn restrict(&self, duration: Option<Duration>) -> bool {
        let deadline = duration
            .filter(|d| !d.is_zero())
            .and_then(|d| i64::try_from(d.as_millis()).ok())
            .and_then(|ms| now().checked_add(ms))
            .unwrap_or(i64::MAX);
        let Ok(mut until) = self.until.lock() else {
            return false;
        };
        *until = deadline.max(*until);
        let temp = self.file.with_extension("tmp");
        let saved = fs::write(&temp, until.to_string())
            .and_then(|_| fs::rename(&temp, &self.file))
            .is_ok();
        let deadline = *until;
        drop(until);
        self.sink.state(if saved { 5 } else { 6 }, deadline, "");
        saved
    }
}

impl ConnectAdmission for Policy {
    fn delay(&self) -> Duration {
        let until = self.until.lock().map(|n| *n).unwrap_or(i64::MAX);
        Duration::from_millis(
            u64::try_from(until.saturating_sub(now()))
                .unwrap_or(0)
                .min(86_400_000),
        )
    }
    fn recheck(&self) -> Duration {
        self.delay()
    }
}

pub struct Events(pub Arc<Policy>);

impl EventHandler for Events {
    fn handle_event(&self, event: Arc<Event>) {
        let policy = &self.0;
        match &*event {
            Event::TemporaryBan(ban) => {
                policy.restrict(Some(ban.expire));
            }
            Event::LoggedOut(_) | Event::StreamReplaced(_) | Event::ClientOutdated(_) => {
                policy.restrict(None);
            }
            Event::ConnectFailure(failure) if !failure.reason.should_reconnect() => {
                policy.restrict(None);
            }
            Event::StreamError(error) if matches!(error.code.as_str(), "429" | "503") => {
                let seconds = if error.code == "429" { 180 } else { 60 };
                policy.restrict(Some(Duration::from_secs(seconds)));
            }
            _ if policy.blocked() => {}
            Event::PairingQrCode(qr) => {
                let ttl = i64::try_from(qr.timeout.as_millis()).unwrap_or(0);
                policy.sink.state(2, now().saturating_add(ttl), &qr.code);
            }
            Event::Connected(_) => policy.sink.state(3, 0, ""),
            // Pairing normally hands off to a new connection. Only a terminal
            // pairing event should end the QR flow during this transition.
            Event::PairSuccess(_) => policy.sink.state(7, 0, ""),
            Event::PairingQrCodesExhausted(_) | Event::PairError(_) => policy.sink.state(8, 0, ""),
            Event::Disconnected(_) | Event::ConnectFailure(_) => policy.sink.state(4, 0, ""),
            _ => {}
        }
    }
}
