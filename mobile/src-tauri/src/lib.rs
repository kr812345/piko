mod brain;
mod hands;
mod loop_engine;
mod model_manager;

use brain::BrainClient;
use serde_json::Value;
use std::sync::Mutex;
use tauri::{AppHandle, Manager, State};

struct AppState {
    brain: Mutex<BrainClient>,
}

#[tauri::command]
async fn execute_voice_prompt(
    prompt: String,
    state: State<'_, AppState>,
    app: AppHandle,
) -> Result<String, String> {
    let client = {
        let guard = state.brain.lock().unwrap();
        BrainClient::new(guard.endpoint.clone(), guard.model.clone())
    };

    let data_dir = app.path().app_data_dir().ok();
    loop_engine::run_turn(&client, &prompt, data_dir).await
}

#[tauri::command]
fn get_tools() -> Value {
    hands::get_schemas()
}

#[tauri::command]
fn check_model_status(app: AppHandle) -> bool {
    model_manager::is_model_installed(&app)
}

#[tauri::command]
async fn start_model_download(app: AppHandle) -> Result<String, String> {
    model_manager::download_model(app).await
}

#[tauri::command]
fn update_brain_config(
    endpoint: String,
    model: String,
    state: State<'_, AppState>,
) -> Result<String, String> {
    let mut guard = state.brain.lock().unwrap();
    guard.endpoint = endpoint.clone();
    guard.model = model.clone();
    Ok(format!("Updated brain to {} with model {}", endpoint, model))
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .plugin(tauri_plugin_opener::init())
        .manage(AppState {
            brain: Mutex::new(BrainClient::new(
                "http://127.0.0.1:11434".into(),
                "qwen2.5:1.5b".into(),
            )),
        })
        .invoke_handler(tauri::generate_handler![
            execute_voice_prompt,
            get_tools,
            check_model_status,
            start_model_download,
            update_brain_config
        ])
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}
