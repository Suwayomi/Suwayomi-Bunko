use std::future::Future;
use std::pin::Pin;

use crate::error::AppResult;

pub type Flow<'a, T> = Pin<Box<dyn Future<Output = AppResult<T>> + Send + 'a>>;

pub type StreamFlow<'a, T> = Pin<Box<dyn futures_util::Stream<Item = AppResult<T>> + Send + 'a>>;

pub async fn logged<T>(flow: impl Future<Output = AppResult<T>>, message: impl FnOnce() -> String) -> AppResult<T> {
    flow.await.inspect_err(|err| tracing::warn!("{}: {err}", message()))
}

macro_rules! forward_interactor {
    (
        $name:ident($field:ident: $repo:path)
        fn($($arg:ident: $ty:ty),*) -> $out:ty = $method:ident($($pass:expr),*),
        $($message:tt)+
    ) => {
        pub struct $name {
            $field: ::std::sync::Arc<dyn $repo>,
        }

        impl $name {
            pub fn new($field: ::std::sync::Arc<dyn $repo>) -> Self {
                Self { $field }
            }

            pub async fn r#await(&self, $($arg: $ty),*) -> $crate::error::AppResult<$out> {
                $crate::core::flow::logged(self.as_flow($($arg),*), || format!($($message)+)).await
            }

            pub fn as_flow(&self, $($arg: $ty),*) -> $crate::core::flow::Flow<'_, $out> {
                self.$field.$method($($pass),*)
            }
        }
    };
}

pub(crate) use forward_interactor;
