use std::sync::atomic::{AtomicI64, Ordering};
use std::time::Duration;

use diesel::prelude::*;
use diesel::sql_types::{BigInt, Text};
use whatsapp_rust::ConnectAdmission;
use whatsapp_rust::types::events::Event;
use whatsapp_rust::wacore::store::error::StoreError;
use whatsapp_rust_sqlite_storage::SharedSqlite;

use crate::runtime::now_millis;

/// One per session database. The engine consults only the in-memory deadline, never SQLite.
pub(crate) struct ReconnectCooldown {
    db: SharedSqlite,
    until_ms: AtomicI64,
    pub(crate) restored_code: Option<u16>,
}

#[derive(QueryableByName)]
struct Deadline {
    #[diesel(sql_type = Text)]
    value: String,
}

impl ReconnectCooldown {
    pub(crate) async fn load(db: SharedSqlite) -> Result<Self, String> {
        let row = db
            .read(|conn| {
                diesel::sql_query(
                    "SELECT value FROM wa_meta_flags WHERE key = 'reconnect_until_ms'",
                )
                .get_result::<Deadline>(conn)
                .optional()
                .map_err(|e| StoreError::Database(Box::new(e)))
            })
            .await
            .map_err(|_| "failed to read reconnect cooldown")?;
        let (until, restored_code) = match row {
            Some(row) => {
                let (deadline, code) = row
                    .value
                    .split_once(':')
                    .ok_or("invalid reconnect cooldown")?;
                let code = match code.parse::<u16>() {
                    Ok(code @ (429 | 503 | 402)) => code,
                    _ => return Err("invalid reconnect reason".into()),
                };
                (
                    deadline
                        .parse::<i64>()
                        .map_err(|_| "invalid reconnect deadline")?,
                    Some(code),
                )
            }
            None => (0, None),
        };
        Ok(Self {
            db,
            until_ms: AtomicI64::new(until),
            restored_code,
        })
    }

    pub(crate) fn remaining(&self, now: i64) -> Duration {
        let ms = self.until_ms.load(Ordering::Acquire).saturating_sub(now);
        Duration::from_millis(ms.max(0) as u64)
    }

    pub(crate) async fn record(&self, event: &Event, now: i64) -> Result<(), StoreError> {
        let (code, wait) = match event {
            Event::StreamError(error) if error.code == "429" => ("429", Duration::from_secs(180)),
            Event::StreamError(error) if error.code == "503" => ("503", Duration::from_secs(60)),
            Event::TemporaryBan(ban) if !ban.expire.is_zero() => ("402", ban.expire),
            _ => return Ok(()),
        };
        let until = now.saturating_add(i64::try_from(wait.as_millis()).unwrap_or(i64::MAX));
        // Block retries before yielding to the writer. A late, shorter write must also lose on disk.
        self.until_ms.fetch_max(until, Ordering::AcqRel);
        self.db
            .run(move |conn| {
                diesel::sql_query(
                    "INSERT INTO wa_meta_flags (key, value) VALUES ('reconnect_until_ms', ?1 || ':' || ?2)
                     ON CONFLICT(key) DO UPDATE SET value = excluded.value
                     WHERE CAST(wa_meta_flags.value AS INTEGER) < ?1",
                )
                .bind::<BigInt, _>(until)
                .bind::<Text, _>(code)
                .execute(conn)
                .map(|_| ())
                .map_err(|e| StoreError::Database(Box::new(e)))
            })
            .await
    }
}

impl ConnectAdmission for ReconnectCooldown {
    fn delay(&self) -> Duration {
        self.remaining(now_millis())
    }

    fn recheck(&self) -> Duration {
        self.delay()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::meta_db::init_storage;
    use std::path::Path;
    use whatsapp_rust::store::{SqliteDatabase, SqliteDatabaseConfig};
    use whatsapp_rust::types::events::{StreamError, TempBanReason, TemporaryBan};

    fn stream(code: &str) -> Event {
        Event::StreamError(StreamError::builder().code(code.to_owned()).build())
    }

    fn ban(seconds: u64) -> Event {
        Event::TemporaryBan(Box::new(
            TemporaryBan::builder()
                .code(TempBanReason::BlockedByUsers)
                .expire(Duration::from_secs(seconds))
                .build(),
        ))
    }

    async fn open(dir: &Path) -> SharedSqlite {
        std::fs::create_dir_all(dir).unwrap();
        let db = SqliteDatabase::open(
            &dir.join("wa_rust.db").to_string_lossy(),
            SqliteDatabaseConfig::default().with_read_pool_size(1),
        )
        .await
        .unwrap();
        let shared = db.store(1).shared();
        init_storage(&dir.to_string_lossy(), &shared).await.unwrap();
        shared
    }

    #[tokio::test]
    async fn restored_wait_is_account_local_and_cannot_be_shortened() {
        let root = std::env::temp_dir().join(format!(
            "wupp-cooldown-{}-{}",
            std::process::id(),
            rand::random::<u64>()
        ));
        let first = root.join("first");
        let second = root.join("second");
        {
            let gate = ReconnectCooldown::load(open(&first).await).await.unwrap();
            assert!(gate.delay().is_zero());
            gate.record(&stream("401"), 1000).await.unwrap();
            gate.record(&ban(0), 1000).await.unwrap();
            assert!(gate.remaining(1000).is_zero());
            gate.record(&stream("429"), 1000).await.unwrap();
            gate.record(&stream("503"), 2000).await.unwrap();
            assert_eq!(gate.remaining(2000), Duration::from_secs(179));
        }
        {
            let gate = ReconnectCooldown::load(open(&first).await).await.unwrap();
            let other = ReconnectCooldown::load(open(&second).await).await.unwrap();
            assert_eq!(gate.restored_code, Some(429));
            assert_eq!(gate.remaining(180_999), Duration::from_millis(1));
            assert!(gate.remaining(181_000).is_zero());
            assert!(other.remaining(2000).is_zero());
            other.record(&stream("503"), 2000).await.unwrap();
            assert_eq!(other.remaining(2000), Duration::from_secs(60));

            let long = ban(3600);
            let short = stream("429");
            let (a, b) = tokio::join!(gate.record(&long, 200_000), gate.record(&short, 201_000));
            a.unwrap();
            b.unwrap();
            assert_eq!(gate.remaining(201_000), Duration::from_secs(3599));
        }
        {
            let gate = ReconnectCooldown::load(open(&first).await).await.unwrap();
            assert_eq!(gate.restored_code, Some(402));
            assert_eq!(gate.remaining(2_000_000), Duration::from_secs(1800));
            assert!(gate.remaining(3_800_000).is_zero());
            assert!(gate.recheck().is_zero());
        }
        std::fs::remove_dir_all(root).unwrap();
    }

    #[tokio::test]
    async fn write_failure_still_blocks_engine_delay_and_recheck() {
        let dir = std::env::temp_dir().join(format!(
            "wupp-delay-{}-{}",
            std::process::id(),
            rand::random::<u64>()
        ));
        {
            let db = open(&dir).await;
            let gate = ReconnectCooldown::load(db.clone()).await.unwrap();
            db.run(|conn| {
                diesel::sql_query("DROP TABLE wa_meta_flags")
                    .execute(conn)
                    .map(|_| ())
                    .map_err(|e| StoreError::Database(Box::new(e)))
            })
            .await
            .unwrap();
            assert!(ReconnectCooldown::load(db).await.is_err());
            assert!(gate.record(&stream("429"), now_millis()).await.is_err());
            assert!(!gate.delay().is_zero());
            assert!(gate.record(&ban(3600), now_millis()).await.is_err());
            assert!(gate.recheck() > Duration::from_secs(180));
        }
        std::fs::remove_dir_all(dir).unwrap();
    }
}
