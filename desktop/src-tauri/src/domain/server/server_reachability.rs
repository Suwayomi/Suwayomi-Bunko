use tokio::sync::watch;

pub struct ServerReachability {
    offline: watch::Sender<bool>,
}

impl Default for ServerReachability {
    fn default() -> Self {
        Self { offline: watch::channel(false).0 }
    }
}

impl ServerReachability {
    pub fn offline(&self) -> watch::Receiver<bool> {
        self.offline.subscribe()
    }

    pub fn is_offline(&self) -> bool {
        *self.offline.borrow()
    }

    pub fn report_reachable(&self) {
        self.offline.send_if_modified(|v| std::mem::replace(v, false));
    }

    pub fn report_unreachable(&self) {
        if !self.is_offline() {
            tracing::info!("Server unreachable");
        }
        self.offline.send_if_modified(|v| !std::mem::replace(v, true));
    }
}
