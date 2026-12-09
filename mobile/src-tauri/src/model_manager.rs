use std::fs::{File, OpenOptions};
use std::io::{Seek, SeekFrom, Write};
use std::path::PathBuf;
use tauri::{AppHandle, Emitter, Manager};

const MODEL_URL: &str = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf";
const MODEL_FILENAME: &str = "qwen2.5-1.5b-instruct-q4_k_m.gguf";
const MODEL_BYTES: u64 = 1_117_320_736;

pub fn get_model_path(app: &AppHandle) -> Result<PathBuf, String> {
    let dir = app
        .path()
        .app_data_dir()
        .map_err(|e| format!("Failed to get app_data_dir: {}", e))?;
    std::fs::create_dir_all(&dir).map_err(|e| e.to_string())?;
    Ok(dir.join(MODEL_FILENAME))
}

pub fn is_model_installed(app: &AppHandle) -> bool {
    if let Ok(path) = get_model_path(app) {
        if path.exists() {
            if let Ok(metadata) = std::fs::metadata(&path) {
                return metadata.len() == MODEL_BYTES;
            }
        }
    }
    false
}

#[derive(Clone, serde::Serialize)]
pub struct DownloadProgress {
    pub total: u64,
    pub downloaded: u64,
    pub percentage: f64,
}

pub async fn download_model(app: AppHandle) -> Result<String, String> {
    let target_path = get_model_path(&app)?;
    let temp_path = target_path.with_extension("partial");

    if target_path.exists() {
        if let Ok(meta) = std::fs::metadata(&target_path) {
            if meta.len() == MODEL_BYTES {
                let _ = app.emit("model-download-complete", ());
                return Ok(target_path.to_string_lossy().to_string());
            }
            let _ = std::fs::remove_file(&target_path);
        }
    }

    let mut downloaded = if temp_path.exists() {
        std::fs::metadata(&temp_path).map(|m| m.len()).unwrap_or(0)
    } else {
        0
    };
    if downloaded > MODEL_BYTES {
        let _ = std::fs::remove_file(&temp_path);
        downloaded = 0;
    }

    let client = reqwest::Client::new();
    let mut request = client.get(MODEL_URL);
    if downloaded > 0 {
        request = request.header("Range", format!("bytes={}-", downloaded));
    }
    let res = request
        .send()
        .await
        .map_err(|e| format!("Failed to start model download: {}", e))?;

    let status = res.status();
    if !(status.is_success() || status.as_u16() == 206) {
        return Err(format!("Download failed ({status})"));
    }

    let total_size = res
        .content_length()
        .map(|len| if status.as_u16() == 206 { downloaded + len } else { len })
        .unwrap_or(MODEL_BYTES);

    if status.as_u16() == 200 && downloaded > 0 {
        let _ = std::fs::remove_file(&temp_path);
        downloaded = 0;
    }

    let mut file = if downloaded > 0 {
        OpenOptions::new()
            .create(true)
            .append(true)
            .open(&temp_path)
            .map_err(|e| e.to_string())?
    } else {
        File::create(&temp_path).map_err(|e| e.to_string())?
    };
    if downloaded > 0 {
        file.seek(SeekFrom::End(0)).map_err(|e| e.to_string())?;
    }

    let mut stream = res.bytes_stream();
    use futures_util::StreamExt;
    while let Some(chunk_res) = stream.next().await {
        let chunk = chunk_res.map_err(|e| format!("Stream error: {}", e))?;
        file.write_all(&chunk).map_err(|e| e.to_string())?;
        downloaded += chunk.len() as u64;
        let pct = (downloaded as f64 / total_size as f64) * 100.0;
        let _ = app.emit(
            "model-download-progress",
            DownloadProgress {
                total: total_size,
                downloaded,
                percentage: (pct * 10.0).round() / 10.0,
            },
        );
    }

    file.flush().map_err(|e| e.to_string())?;
    if downloaded < MODEL_BYTES {
        return Err(format!(
            "Download closed early at {downloaded} of {MODEL_BYTES}"
        ));
    }
    std::fs::rename(&temp_path, &target_path).map_err(|e| e.to_string())?;

    let _ = app.emit("model-download-complete", ());
    Ok(target_path.to_string_lossy().to_string())
}
