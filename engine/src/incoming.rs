use crate::Sink;
use std::sync::Arc;
use std::time::Duration;
use tokio::sync::{mpsc, oneshot};
use whatsapp_rust::client::Client;
use whatsapp_rust::prelude::InboundMessage;
use whatsapp_rust::proto_helpers::MessageExt;
use whatsapp_rust::types::message::MessageInfo;
use whatsapp_rust::wacore_binary::JidExt;
use whatsapp_rust::waproto::whatsapp::{Message, message::protocol_message::Type};
use whatsapp_rust::{HookResult, InboundDurabilityHook};

const MAX_BYTES: usize = 1 << 20;
const MAX_RECORDS: u32 = 256;

#[derive(Default)]
struct Batch {
    count: u32,
    bytes: Vec<u8>,
}

impl Batch {
    fn field(&mut self, text: &str) -> HookResult {
        let len = u32::try_from(text.len())?;
        if self.bytes.len() + 4 + text.len() > MAX_BYTES {
            return Err("batch too large".into());
        }
        self.bytes.extend(len.to_be_bytes());
        self.bytes.extend(text.as_bytes());
        Ok(())
    }

    fn push(&mut self, info: &MessageInfo, msg: &Message, timer: Option<u32>) -> HookResult {
        let source = &info.source;
        let chat = &source.chat;
        if info.is_status_stanza
            || !(chat.is_group() || chat.is_pn() || chat.is_lid())
            || msg.is_view_once()
            || whatsapp_rust::ScheduledMessage::from_message(msg).is_some()
        {
            return Ok(());
        }
        let base = msg.get_base_message();
        let revoked = base
            .protocol_message
            .as_option()
            .filter(|m| m.r#type == Some(Type::REVOKE))
            .and_then(|m| m.key.as_option()?.id.as_deref());
        let time = info.timestamp.as_millis();
        let expiry = timer
            .or_else(|| base.context_info()?.expiration)
            .unwrap_or_default();
        let expires_at = match expiry {
            0 if msg.is_ephemeral() && revoked.is_none() => return Err("missing expiry".into()),
            0 => 0,
            seconds => time
                .checked_add(i64::from(seconds) * 1000)
                .ok_or("invalid expiry")?,
        };
        let (kind, id, body) = if let Some(id) = revoked {
            (2, id.to_owned(), "")
        } else if let Some(text) = base.text_content() {
            (u8::from(source.is_from_me), info.id.to_string(), text)
        } else {
            return Ok(());
        };
        if id.is_empty() || time <= 0 || self.count >= MAX_RECORDS {
            return Err("invalid inbound record".into());
        }
        self.bytes.push(kind);
        self.bytes.push(u8::from(chat.is_group()));
        self.bytes.extend(time.to_be_bytes());
        self.bytes.extend(expires_at.to_be_bytes());
        self.field(&chat.to_string())?;
        self.field(&id)?;
        self.field(&source.sender.to_string())?;
        self.field(body)?;
        self.count += 1;
        Ok(())
    }

    fn encode(self) -> Vec<u8> {
        let mut bytes = Vec::with_capacity(self.bytes.len() + 8);
        bytes.extend(1u32.to_be_bytes());
        bytes.extend(self.count.to_be_bytes());
        bytes.extend(self.bytes);
        bytes
    }
}

struct Pending {
    batch: Batch,
    done: oneshot::Sender<bool>,
}

pub struct Incoming(mpsc::Sender<Pending>);

impl Incoming {
    pub fn start(sink: Arc<dyn Sink>) -> (Self, tokio::task::JoinHandle<()>) {
        let (tx, rx) = mpsc::channel(8);
        (Self(tx), tokio::spawn(drain(rx, sink)))
    }

    async fn commit(&self, batch: Batch) -> HookResult {
        if batch.count == 0 {
            return Ok(());
        }
        let (done, result) = oneshot::channel();
        self.0
            .send(Pending { batch, done })
            .await
            .map_err(|_| "session closed")?;
        if result.await? {
            Ok(())
        } else {
            Err("commit failed".into())
        }
    }
}

#[async_trait::async_trait]
impl InboundDurabilityHook for Incoming {
    async fn on_messages(&self, _: Arc<Client>, messages: &[InboundMessage]) -> HookResult {
        let mut batch = Batch::default();
        for item in messages {
            batch.push(&item.info, &item.message, item.ephemeral_expiration)?;
        }
        self.commit(batch).await
    }
}

// Never split an SDK commit. Coalesce adjacent live commits for up to 8 ms.
async fn drain(mut rx: mpsc::Receiver<Pending>, sink: Arc<dyn Sink>) {
    let mut pending = rx.recv().await;
    while let Some(first) = pending.take() {
        let mut batch = first.batch;
        let mut replies = vec![first.done];
        let until = tokio::time::Instant::now() + Duration::from_millis(8);
        while let Ok(Some(next)) = tokio::time::timeout_at(until, rx.recv()).await {
            if batch.count + next.batch.count > MAX_RECORDS
                || batch.bytes.len() + next.batch.bytes.len() > MAX_BYTES
            {
                pending = Some(next);
                break;
            }
            batch.count += next.batch.count;
            batch.bytes.extend(next.batch.bytes);
            replies.push(next.done);
        }
        let target = sink.clone();
        let ok = matches!(
            tokio::task::spawn_blocking(move || target.commit(&batch.encode())).await,
            Ok(true)
        );
        for reply in replies {
            // Cancellation drops the waiter. The Room commit can still have succeeded.
            let _ = reply.send(ok);
        }
        if pending.is_none() {
            pending = rx.recv().await;
        }
    }
}

#[cfg(test)]
#[path = "incoming_tests.rs"]
mod tests;
