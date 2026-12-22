use std::sync::{Arc, Mutex, PoisonError};

use tokio::sync::oneshot;

pub struct NewestFirst {
    state: Mutex<Waiting>,
}

struct Waiting {
    free: usize,
    queue: Vec<oneshot::Sender<Pass>>,
}

pub struct Pass(Option<Arc<NewestFirst>>);

impl NewestFirst {
    pub fn new(passes: usize) -> Arc<Self> {
        Arc::new(Self { state: Mutex::new(Waiting { free: passes, queue: Vec::new() }) })
    }

    pub async fn enter(self: &Arc<Self>) -> Pass {
        loop {
            let turn = {
                let mut state = self.state.lock().unwrap_or_else(PoisonError::into_inner);
                if state.free > 0 {
                    state.free -= 1;
                    return Pass(Some(Arc::clone(self)));
                }
                let (tx, rx) = oneshot::channel();
                state.queue.push(tx);
                rx
            };
            if let Ok(pass) = turn.await {
                return pass;
            }
        }
    }

    fn leave(self: &Arc<Self>) {
        let mut state = self.state.lock().unwrap_or_else(PoisonError::into_inner);
        while let Some(next) = state.queue.pop() {
            match next.send(Pass(Some(Arc::clone(self)))) {
                Ok(()) => return,
                Err(mut unused) => drop(unused.0.take()),
            }
        }
        state.free += 1;
    }

    #[cfg(test)]
    fn free(&self) -> usize {
        self.state.lock().unwrap_or_else(PoisonError::into_inner).free
    }
}

impl Drop for Pass {
    fn drop(&mut self) {
        if let Some(gate) = self.0.take() {
            gate.leave();
        }
    }
}

#[cfg(test)]
mod tests {
    use std::sync::Arc;

    use tokio::sync::Mutex;

    use super::NewestFirst;

    #[tokio::test]
    async fn the_newest_waiter_goes_first_and_a_dropped_one_gives_its_turn_back() {
        let gate = NewestFirst::new(1);
        let first = gate.enter().await;
        let order = Arc::new(Mutex::new(Vec::new()));
        let mut waiting = Vec::new();
        for n in 0..3 {
            let gate = Arc::clone(&gate);
            let order = Arc::clone(&order);
            waiting.push(tokio::spawn(async move {
                let _pass = gate.enter().await;
                order.lock().await.push(n);
            }));
            tokio::task::yield_now().await;
        }
        let gave_up = {
            let gate = Arc::clone(&gate);
            tokio::spawn(async move {
                let _pass = gate.enter().await;
            })
        };
        tokio::task::yield_now().await;
        gave_up.abort();
        let _ = gave_up.await;
        drop(first);
        for task in waiting {
            task.await.unwrap();
        }
        assert_eq!(*order.lock().await, vec![2, 1, 0]);
        assert_eq!(gate.free(), 1);
    }
}
