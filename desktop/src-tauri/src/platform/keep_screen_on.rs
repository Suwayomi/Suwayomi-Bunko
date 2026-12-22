use crate::error::AppResult;

pub async fn set(window: &tauri::WebviewWindow, on: bool) -> AppResult<()> {
    #[cfg(target_os = "linux")]
    {
        linux::set(window, on).await
    }
    #[cfg(windows)]
    {
        window.run_on_main_thread(move || windows::set(on)).map_err(|e| crate::error::AppError::Platform(e.to_string()))
    }
    #[cfg(not(any(target_os = "linux", windows)))]
    {
        let _ = (window, on);
        Ok(())
    }
}

#[cfg(target_os = "linux")]
mod linux {
    use std::cell::RefCell;
    use std::sync::LazyLock;
    use std::time::Duration;

    use gtk::glib::prelude::*;
    use gtk::prelude::*;
    use wayland_backend::client::{Backend, ObjectId};
    use wayland_client::globals::{registry_queue_init, GlobalListContents};
    use wayland_client::protocol::wl_registry::WlRegistry;
    use wayland_client::protocol::wl_surface::WlSurface;
    use wayland_client::{Connection, Dispatch, EventQueue, Proxy, QueueHandle};
    use wayland_protocols::wp::idle_inhibit::zv1::client::zwp_idle_inhibit_manager_v1::ZwpIdleInhibitManagerV1;
    use wayland_protocols::wp::idle_inhibit::zv1::client::zwp_idle_inhibitor_v1::ZwpIdleInhibitorV1;

    use crate::core::blocking::blocking;
    use crate::error::{AppError, AppResult};

    const APP_NAME: &str = "Suwayomi-Bunko";
    const REASON: &str = "Reading";
    const SCREENSAVER: &str = "org.freedesktop.ScreenSaver";
    const SCREENSAVER_PATH: &str = "/org/freedesktop/ScreenSaver";
    const DBUS_TIMEOUT: Duration = Duration::from_secs(2);

    struct Wayland;

    impl Dispatch<WlRegistry, GlobalListContents> for Wayland {
        fn event(_: &mut Self, _: &WlRegistry, _: <WlRegistry as Proxy>::Event, _: &GlobalListContents, _: &Connection, _: &QueueHandle<Self>) {}
    }

    wayland_client::delegate_noop!(Wayland: ignore ZwpIdleInhibitManagerV1);
    wayland_client::delegate_noop!(Wayland: ignore ZwpIdleInhibitorV1);

    struct WaylandInhibitor {
        connection: Connection,
        inhibitor: ZwpIdleInhibitorV1,
        _queue: EventQueue<Wayland>,
    }

    enum Held {
        Nothing,
        Wayland,
        ScreenSaver { connection: dbus::blocking::Connection, cookie: u32 },
    }

    static HELD: LazyLock<tokio::sync::Mutex<Held>> = LazyLock::new(|| tokio::sync::Mutex::new(Held::Nothing));

    thread_local! {
        static WAYLAND: RefCell<Option<WaylandInhibitor>> = const { RefCell::new(None) };
    }

    pub async fn set(window: &tauri::WebviewWindow, on: bool) -> AppResult<()> {
        let mut held = HELD.lock().await;
        if on == !matches!(*held, Held::Nothing) {
            return Ok(());
        }
        if !on {
            match std::mem::replace(&mut *held, Held::Nothing) {
                Held::Nothing => {}
                Held::Wayland => on_main(window, release_wayland).await?,
                Held::ScreenSaver { connection, cookie } => blocking(move || uninhibit(&connection, cookie)).await?,
            }
            return Ok(());
        }
        let target = window.clone();
        let wayland = on_main(window, move || match target.gtk_window() {
            Ok(gtk) => hold_wayland(&gtk),
            Err(err) => {
                tracing::warn!("Keep screen on: no window ({err})");
                false
            }
        });
        if wayland.await? {
            *held = Held::Wayland;
            return Ok(());
        }
        match blocking(inhibit).await? {
            Some((connection, cookie)) => *held = Held::ScreenSaver { connection, cookie },
            None => tracing::info!("Keep screen on: neither Wayland idle-inhibit nor org.freedesktop.ScreenSaver is available"),
        }
        Ok(())
    }

    async fn on_main<T: Send + 'static>(window: &tauri::WebviewWindow, work: impl FnOnce() -> T + Send + 'static) -> AppResult<T> {
        let (done, result) = tokio::sync::oneshot::channel();
        window
            .run_on_main_thread(move || {
                let _ = done.send(work());
            })
            .map_err(|e| AppError::Platform(e.to_string()))?;
        result.await.map_err(|_| AppError::Platform("The main thread dropped the request".to_owned()))
    }

    fn hold_wayland(window: &gtk::ApplicationWindow) -> bool {
        WAYLAND.with(|held| {
            let mut held = held.borrow_mut();
            if held.is_none() {
                *held = wayland(window);
            }
            held.is_some()
        })
    }

    fn release_wayland() {
        if let Some(WaylandInhibitor { connection, inhibitor, .. }) = WAYLAND.with(|held| held.borrow_mut().take()) {
            inhibitor.destroy();
            let _ = connection.flush();
        }
    }

    fn wayland(window: &gtk::ApplicationWindow) -> Option<WaylandInhibitor> {
        let gdk_window = window.window()?;
        let display = gdk_window.display();
        if display.type_().name() != "GdkWaylandDisplay" {
            return None;
        }
        let (display_ptr, surface_ptr) = unsafe {
            (
                gdk_wayland_sys::gdk_wayland_display_get_wl_display(display.as_ptr() as *mut _),
                gdk_wayland_sys::gdk_wayland_window_get_wl_surface(gdk_window.as_ptr() as *mut _),
            )
        };
        if display_ptr.is_null() || surface_ptr.is_null() {
            return None;
        }
        let backend = unsafe { Backend::from_foreign_display(display_ptr as *mut _) };
        let connection = Connection::from_backend(backend);
        let (globals, queue) = registry_queue_init::<Wayland>(&connection).ok()?;
        let handle = queue.handle();
        let manager: ZwpIdleInhibitManagerV1 = globals.bind(&handle, 1..=1, ()).ok()?;
        let surface_id = unsafe { ObjectId::from_ptr(WlSurface::interface(), surface_ptr as *mut _) }.ok()?;
        let surface = WlSurface::from_id(&connection, surface_id).ok()?;
        let inhibitor = manager.create_inhibitor(&surface, &handle, ());
        manager.destroy();
        connection.flush().ok()?;
        Some(WaylandInhibitor { connection, inhibitor, _queue: queue })
    }

    fn inhibit() -> Option<(dbus::blocking::Connection, u32)> {
        let connection = dbus::blocking::Connection::new_session().ok()?;
        let proxy = connection.with_proxy(SCREENSAVER, SCREENSAVER_PATH, DBUS_TIMEOUT);
        let (cookie,): (u32,) = proxy.method_call(SCREENSAVER, "Inhibit", (APP_NAME, REASON)).ok()?;
        drop(proxy);
        Some((connection, cookie))
    }

    fn uninhibit(connection: &dbus::blocking::Connection, cookie: u32) {
        let proxy = connection.with_proxy(SCREENSAVER, SCREENSAVER_PATH, DBUS_TIMEOUT);
        let released: Result<(), _> = proxy.method_call(SCREENSAVER, "UnInhibit", (cookie,));
        if let Err(err) = released {
            tracing::warn!("Keep screen on: UnInhibit failed ({err})");
        }
    }
}

#[cfg(windows)]
mod windows {
    use windows_sys::Win32::System::Power::{SetThreadExecutionState, ES_CONTINUOUS, ES_DISPLAY_REQUIRED};

    pub fn set(on: bool) {
        let state = if on { ES_CONTINUOUS | ES_DISPLAY_REQUIRED } else { ES_CONTINUOUS };
        unsafe {
            SetThreadExecutionState(state);
        }
    }
}
