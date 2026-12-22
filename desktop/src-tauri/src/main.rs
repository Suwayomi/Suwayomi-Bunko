#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use bunko_lib::core::logfile;
use bunko_lib::platform::os;

fn main() {
    match std::env::args().nth(1).as_deref() {
        Some("-V" | "--version") => return println!("bunko-desktop {}", env!("CARGO_PKG_VERSION")),
        Some("-h" | "--help") => {
            return println!("Bunko — a server-first Suwayomi client\n\nusage: bunko-desktop [--version | --help]")
        }
        _ => {}
    }
    os::tune_allocator();
    init_logging();
    bunko_lib::run();
}

fn init_logging() {
    use tracing_subscriber::layer::SubscriberExt;
    use tracing_subscriber::util::SubscriberInitExt;
    use tracing_subscriber::Layer;

    let filter = || {
        tracing_subscriber::EnvFilter::try_from_default_env()
            .unwrap_or_else(|_| tracing_subscriber::EnvFilter::new("bunko_lib=info,bunko_desktop=info"))
    };
    let path = logfile::log_path();
    let file = path.as_deref().and_then(|p| match logfile::LogFile::open(p) {
        Ok(f) => Some(f),
        Err(err) => {
            eprintln!("bunko: no log file at {}: {err}", p.display());
            None
        }
    });
    let file_layer = file.map(|f| {
        tracing_subscriber::fmt::layer()
            .with_ansi(false)
            .with_writer(f)
            .with_filter(filter())
    });
    tracing_subscriber::registry()
        .with(tracing_subscriber::fmt::layer().with_filter(filter()))
        .with(file_layer)
        .init();
    if let Some(path) = path {
        logfile::install_panic_hook(path);
    }
    tracing::info!("Bunko {} starting", env!("CARGO_PKG_VERSION"));
}
