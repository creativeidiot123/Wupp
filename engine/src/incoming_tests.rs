use super::*;
use std::sync::Mutex;
use whatsapp_rust::prelude::MessageBuilderExt;
use whatsapp_rust::wacore::time::from_millis;

fn info() -> MessageInfo {
    let mut info = MessageInfo::default();
    info.source.chat = "123@g.us".parse().unwrap();
    info.source.sender = "456@s.whatsapp.net".parse().unwrap();
    info.timestamp = from_millis(1000).unwrap();
    info.id = "x".into();
    info
}

fn text() -> Batch {
    let mut batch = Batch::default();
    batch
        .push(&info(), &Message::text("hello 👋"), Some(60), "")
        .unwrap();
    batch
}

#[derive(Default)]
struct Receiver(Mutex<Vec<Vec<u8>>>);

impl Sink for Receiver {
    fn state(&self, _: i32, _: i64, _: &str) {}
    fn commit(&self, data: &[u8]) -> bool {
        let mut batches = self.0.lock().unwrap();
        batches.push(data.to_vec());
        batches.len() > 1
    }
}

#[tokio::test]
async fn failed_transaction_rejects_all_waiters_then_replay_can_commit() {
    let receiver = Arc::new(Receiver::default());
    let (incoming, worker) = Incoming::start(receiver.clone());
    let (a, b) = tokio::join!(incoming.commit(text()), incoming.commit(text()));
    assert!(a.is_err() && b.is_err());
    incoming.commit(text()).await.unwrap();
    drop(incoming);
    worker.await.unwrap();
    let batches = receiver.0.lock().unwrap();
    assert_eq!(batches.len(), 2);
    assert_eq!(&batches[0][..8], &[0, 0, 0, 2, 0, 0, 0, 2]);
    assert_eq!(&batches[1][8..10], &[0, 1]);
    assert_eq!(&batches[1][18..26], &61000_i64.to_be_bytes());
    assert!(batches[1].ends_with("hello 👋".as_bytes()));
}

#[test]
fn linked_device_messages_use_the_account_address() {
    let mut device = info();
    device.source.chat = "12025550101:3@s.whatsapp.net".parse().unwrap();
    let mut batch = Batch::default();
    batch
        .push(&device, &Message::text("hello"), None, "456@lid")
        .unwrap();
    let address = b"12025550101@s.whatsapp.net";
    assert_eq!(&batch.bytes[22..22 + address.len()], address);
}

#[test]
fn rejects_oversized_input_and_skips_view_once() {
    let mut msg = Message::text("secret");
    msg.view_once_message =
        whatsapp_rust::waproto::protobuf::MessageField::some(Default::default());
    let mut batch = Batch::default();
    batch.push(&info(), &msg, None, "").unwrap();
    assert!(batch.bytes.is_empty());
    assert!(
        batch
            .push(&info(), &Message::text("x".repeat(MAX_BYTES)), None, "")
            .is_err()
    );
}
