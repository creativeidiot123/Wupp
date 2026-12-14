use jni::objects::{GlobalRef, JObject, JString, JValue};
use jni::{JNIEnv, JavaVM};
use std::path::Path;
use std::sync::{Arc, LazyLock};
use tokio::runtime::{Builder, Runtime};

use crate::{Sink, open, slot};

static RUNTIME: LazyLock<std::io::Result<Runtime>> = LazyLock::new(|| {
    Builder::new_multi_thread()
        .worker_threads(2)
        .enable_all()
        .build()
});

struct Android {
    vm: JavaVM,
    target: GlobalRef,
}

impl Android {
    fn call(
        &self,
        action: impl FnOnce(&mut JNIEnv, &JObject) -> jni::errors::Result<bool>,
    ) -> bool {
        let Ok(mut env) = self.vm.attach_current_thread() else {
            return false;
        };
        let result = env.with_local_frame(4, |env| action(env, self.target.as_obj()));
        if result.is_err() && env.exception_check().unwrap_or(false) {
            let _ = env.exception_clear();
        }
        matches!(result, Ok(true))
    }
}

impl Sink for Android {
    fn state(&self, code: i32, deadline: i64, data: &str) {
        self.call(|env, target| {
            let data = env.new_string(data)?;
            env.call_method(
                target,
                "update",
                "(IJLjava/lang/String;)V",
                &[
                    JValue::Int(code),
                    JValue::Long(deadline),
                    JValue::Object(&data),
                ],
            )?;
            Ok(true)
        });
    }

    fn commit(&self, batch: &[u8]) -> bool {
        self.call(|env, target| {
            let data = env.byte_array_from_slice(batch)?;
            env.call_method(target, "commit", "([B)Z", &[JValue::Object(&data)])?
                .z()
        })
    }
}

fn string(env: &mut JNIEnv, value: &JString) -> Option<String> {
    env.get_string(value).ok().map(Into::into)
}

// SAFETY: the exported names and JVM descriptors match WebNative in the debug APK.
// JNI references stay in their call frame except the per-session GlobalRef.
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wupp_next_WebNative_open(
    mut env: JNIEnv,
    _: JObject,
    index: i32,
    root: JString,
    callback: JObject,
) -> i64 {
    let (Ok(rt), Some(root)) = (RUNTIME.as_ref(), string(&mut env, &root)) else {
        return 0;
    };
    if callback.is_null() {
        return 0;
    }
    let (Ok(vm), Ok(target)) = (env.get_java_vm(), env.new_global_ref(callback)) else {
        return 0;
    };
    rt.block_on(open(
        index,
        Path::new(&root),
        Arc::new(Android { vm, target }),
    ))
    .unwrap_or(0)
}

// SAFETY: matches WebNative.start(int, long).
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wupp_next_WebNative_start(
    _: JNIEnv,
    _: JObject,
    index: i32,
    handle: i64,
) -> i32 {
    let (Ok(rt), Ok(slot)) = (RUNTIME.as_ref(), slot(index)) else {
        return 0;
    };
    rt.block_on(async { i32::from(slot.lock().await.start(handle).is_ok()) })
}

// SAFETY: matches WebNative.close(int, long, boolean).
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wupp_next_WebNative_close(
    _: JNIEnv,
    _: JObject,
    index: i32,
    handle: i64,
    unlink: jni::sys::jboolean,
) -> i32 {
    let (Ok(rt), Ok(slot)) = (RUNTIME.as_ref(), slot(index)) else {
        return 0;
    };
    rt.block_on(async {
        slot.lock()
            .await
            .close(handle, unlink != 0)
            .await
            .unwrap_or(0)
    })
}

// SAFETY: matches WebNative.send(int, long, String, String, String).
#[unsafe(no_mangle)]
pub extern "system" fn Java_com_wupp_next_WebNative_send(
    mut env: JNIEnv,
    _: JObject,
    index: i32,
    handle: i64,
    chat: JString,
    id: JString,
    text: JString,
) -> i32 {
    let (Ok(rt), Ok(slot)) = (RUNTIME.as_ref(), slot(index)) else {
        return 0;
    };
    let Some(chat) = string(&mut env, &chat) else {
        return 0;
    };
    let Some(id) = string(&mut env, &id) else {
        return 0;
    };
    let Some(text) = string(&mut env, &text) else {
        return 0;
    };
    rt.block_on(async {
        slot.lock()
            .await
            .send(handle, &chat, &id, &text)
            .await
            .unwrap_or(0)
    })
}
