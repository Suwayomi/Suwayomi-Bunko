use tauri::State;

use crate::domain::discord::model::discord_payloads::ReadingActivity;
use crate::error::AppResult;
use crate::ManagedServices;

#[tauri::command]
#[specta::specta]
pub async fn start_discord_presence(services: State<'_, ManagedServices>, foreground: bool) -> AppResult<()> {
    let presence = &services.domain.discord_presence;
    presence.set_reading(None);
    presence.set_foreground(foreground);
    presence.start();
    Ok(())
}

#[tauri::command]
#[specta::specta]
pub async fn set_discord_reading(services: State<'_, ManagedServices>, activity: Option<ReadingActivity>) -> AppResult<()> {
    services.domain.discord_presence.set_reading(activity);
    Ok(())
}

#[tauri::command]
#[specta::specta]
pub async fn set_discord_foreground(services: State<'_, ManagedServices>, foreground: bool) -> AppResult<()> {
    services.domain.discord_presence.set_foreground(foreground);
    Ok(())
}
