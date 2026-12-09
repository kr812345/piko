use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::time::Duration;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ChatMessage {
    pub role: String,
    pub content: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub tool_calls: Option<Value>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub tool_name: Option<String>,
}

#[derive(Debug, Serialize, Deserialize)]
pub struct BrainReply {
    pub text: String,
    pub tool: Option<String>,
    pub args: Option<Value>,
}

pub struct BrainClient {
    pub endpoint: String,
    pub model: String,
    client: reqwest::Client,
}

impl BrainClient {
    pub fn new(endpoint: String, model: String) -> Self {
        let client = reqwest::Client::builder()
            .timeout(Duration::from_secs(60))
            .build()
            .unwrap_or_default();
        Self { endpoint, model, client }
    }

    pub async fn reply(&self, messages: &[ChatMessage], tools: Value) -> Result<BrainReply, String> {
        let payload = json!({
            "model": self.model,
            "messages": messages,
            "tools": tools,
            "stream": false,
            "think": false,
            "keep_alive": -1
        });

        let url = format!("{}/api/chat", self.endpoint.trim_end_matches('/'));
        let res = self.client
            .post(&url)
            .json(&payload)
            .send()
            .await
            .map_err(|e| format!("Failed to connect to Brain at {}: {}", url, e))?;

        if !res.status().is_success() {
            let status = res.status();
            let err_text = res.text().await.unwrap_or_default();
            return Err(format!("Brain error ({}): {}", status, err_text));
        }

        let body: Value = res.json().await.map_err(|e| format!("Parse error: {}", e))?;
        let msg = body.get("message").cloned().unwrap_or(Value::Null);

        let content_raw = msg.get("content").and_then(|v| v.as_str()).unwrap_or("");
        let text = strip_think(content_raw);

        let tool_calls = msg.get("tool_calls").and_then(|v| v.as_array());
        if let Some(calls) = tool_calls {
            if let Some(first) = calls.first() {
                let func = first.get("function").cloned().unwrap_or(Value::Null);
                let name = func.get("name").and_then(|v| v.as_str()).unwrap_or("").to_string();
                let args_val = func.get("arguments").cloned().unwrap_or(json!({}));
                let args = if args_val.is_string() {
                    serde_json::from_str(args_val.as_str().unwrap()).unwrap_or(json!({}))
                } else {
                    args_val
                };
                return Ok(BrainReply {
                    text,
                    tool: if name.is_empty() { None } else { Some(name) },
                    args: Some(args),
                });
            }
        }

        Ok(BrainReply {
            text,
            tool: None,
            args: None,
        })
    }
}

fn strip_think(text: &str) -> String {
    if let Some((_, after)) = text.split_once("</think>") {
        after.trim().to_string()
    } else {
        text.trim().to_string()
    }
}
