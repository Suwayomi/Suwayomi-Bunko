pub mod commands;
pub mod core;
pub mod data;
pub mod domain;
pub mod error;
pub mod events;
pub mod images;
pub mod platform;
pub mod state;

use std::sync::Arc;

use tauri::{AppHandle, Manager};

use crate::core::secrets::SecretStore;
use crate::data::data_component::DataComponent;
use crate::domain::domain_component::DomainComponent;
use crate::domain::reader::page_image_store::PageImageStore;
use crate::state::{AppPaths, AppState};

pub struct ManagedServices {
    pub state: Arc<AppState>,
    pub secrets: Arc<SecretStore>,
    pub data: Arc<DataComponent>,
    pub domain: Arc<DomainComponent>,
    pub page_image_store: PageImageStore,
    pub images: Arc<images::Images>,
}

fn fatal(what: &str, err: impl std::fmt::Display) -> ! {
    tracing::error!("{what}: {err}");
    std::process::exit(1);
}

pub fn run() {
    let paths = AppPaths::resolve().unwrap_or_else(|e| fatal("Could not prepare the app folders", e));
    let settings = core::prefs::load(&paths.settings_path);
    let secrets = Arc::new(SecretStore::new(&paths.config_dir));
    let data = DataComponent::new(&settings, Arc::clone(&secrets))
        .map(Arc::new)
        .unwrap_or_else(|e| fatal("Could not set up the server connection", e));
    let state = Arc::new(AppState::new(paths, settings.clone()));
    let cache_limits = settings.cache_limits();
    let domain = Arc::new(DomainComponent::new(&data, &settings, &state.paths, Arc::clone(&state.events)));

    let bindings = commands::bindings();
    let builder = tauri::Builder::default()
        .plugin(tauri_plugin_single_instance::init(|app, _args, _cwd| show_main(app)))
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_opener::init())
        .register_asynchronous_uri_scheme_protocol(images::SCHEME, |ctx, request, responder| {
            images::handle(ctx.app_handle(), request, responder);
        })
        .setup(move |app| {
            let handle = app.handle().clone();
            events::spawn_pump(handle.clone(), Arc::clone(&state), data.server_reachability.offline());
            let accents = Arc::clone(&domain.cover_accents);
            let on_cover_written = Box::new(move |file: &std::path::Path| accents.cover_cached(file));
            let images = Arc::new(images::Images::new(
                state.paths.images_dir.clone(),
                state.paths.chapters_dir.clone(),
                cache_limits,
                on_cover_written,
            ));
            images.start();
            domain.reader_progress_sync.start(data.server_reachability.offline());
            domain.server_subscriptions.start();
            domain.auto_delete_downloads.start();
            domain.sync_track_progress.start();
            domain.update_check_worker.setup_task();
            domain.offline_chapters.start();
            domain.cover_accents.start();
            app.manage(ManagedServices {
                state: Arc::clone(&state),
                secrets: Arc::clone(&secrets),
                data: Arc::clone(&data),
                domain: Arc::clone(&domain),
                page_image_store: PageImageStore::new(platform::dirs::pictures()),
                images,
            });
            show_main(&handle);
            Ok(())
        })
        .on_window_event(|window, event| {
            if window.label() != commands::MAIN {
                return;
            }
            match event {
                tauri::WindowEvent::Destroyed => {
                    if let Some(services) = window.app_handle().try_state::<ManagedServices>() {
                        services.domain.reader_progress_sync.flush();
                        services.state.trigger_shutdown();
                    }
                }
                tauri::WindowEvent::CloseRequested { api, .. } => {
                    let Some(services) = window.app_handle().try_state::<ManagedServices>() else {
                        return;
                    };
                    let confirm = services.state.settings.try_read().is_ok_and(|s| s.confirm_exit);
                    api.prevent_close();
                    services.state.events.publish(events::ExitRequested { confirm });
                    if !confirm {
                        let window = window.clone();
                        tauri::async_runtime::spawn(async move {
                            tokio::time::sleep(crate::core::cadence::EXIT_FLUSH_GRACE).await;
                            let _ = window.destroy();
                        });
                    }
                }
                _ => {}
            }
        })
        .invoke_handler(commands::main_only(bindings.invoke_handler()));

    if let Err(err) = builder.run(tauri::generate_context!()) {
        fatal("The app stopped", err);
    }
}

fn show_main(app: &AppHandle) {
    if let Some(window) = app.get_webview_window(commands::MAIN) {
        let _ = window.show();
        let _ = window.unminimize();
        let _ = window.set_focus();
    }
}
