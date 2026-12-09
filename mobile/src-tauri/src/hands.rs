use chrono::Local;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::fs::OpenOptions;
use std::io::Write;
use std::path::PathBuf;

#[derive(Debug, Serialize, Deserialize)]
pub struct ToolCall {
    pub id: Option<String>,
    pub name: String,
    pub arguments: Value,
}

pub fn get_schemas() -> Value {
    json!([
        {
            "type": "function",
            "function": {
                "name": "clock",
                "description": "Current local date and time.",
                "parameters": {
                    "type": "object",
                    "properties": {}
                }
            }
        },
        {
            "type": "function",
            "function": {
                "name": "note",
                "description": "Append one line to the local note file / to-do list.",
                "parameters": {
                    "type": "object",
                    "properties": {
                        "text": {
                            "type": "string",
                            "description": "The item or note content to save"
                        }
                    },
                    "required": ["text"]
                }
            }
        },
        {
            "type": "function",
            "function": {
                "name": "alarm",
                "description": "Set an alarm or timer.",
                "parameters": {
                    "type": "object",
                    "properties": {
                        "hour": {"type": "integer", "description": "Hour in 24h format (0-23)"},
                        "minute": {"type": "integer", "description": "Minute (0-59)"},
                        "message": {"type": "string", "description": "Alarm label"}
                    },
                    "required": ["hour", "minute"]
                }
            }
        },
        {
            "type": "function",
            "function": {
                "name": "call_contact",
                "description": "Call a person by contact name or phone number.",
                "parameters": {
                    "type": "object",
                    "properties": {
                        "name_or_number": {
                            "type": "string",
                            "description": "Contact name (e.g. mom, alex) or phone number to call"
                        }
                    },
                    "required": ["name_or_number"]
                }
            }
        },
        {
            "type": "function",
            "function": {
                "name": "send_sms",
                "description": "Send an SMS text message to a contact or phone number.",
                "parameters": {
                    "type": "object",
                    "properties": {
                        "recipient": {
                            "type": "string",
                            "description": "Name or phone number of the recipient"
                        },
                        "message": {
                            "type": "string",
                            "description": "Text message body"
                        }
                    },
                    "required": ["recipient", "message"]
                }
            }
        },
        {
            "type": "function",
            "function": {
                "name": "whatsapp",
                "description": "Send a WhatsApp message to a contact or phone number.",
                "parameters": {
                    "type": "object",
                    "properties": {
                        "name_or_number": {
                            "type": "string",
                            "description": "Recipient name or phone number"
                        },
                        "message": {
                            "type": "string",
                            "description": "Message to send via WhatsApp"
                        }
                    },
                    "required": ["name_or_number", "message"]
                }
            }
        },
        {
            "type": "function",
            "function": {
                "name": "play_music",
                "description": "Play a track, artist, album, or playlist on Spotify.",
                "parameters": {
                    "type": "object",
                    "properties": {
                        "query": {
                            "type": "string",
                            "description": "Song name, artist, or playlist to search and play"
                        }
                    },
                    "required": ["query"]
                }
            }
        }
    ])
}

pub fn execute_tool(name: &str, args: &Value, data_dir: Option<PathBuf>) -> String {
    match name {
        "clock" => {
            let now = Local::now();
            now.format("%A %d %B %Y, %H:%M").to_string()
        }
        "note" => {
            let text = args.get("text").and_then(|v| v.as_str()).unwrap_or("").trim();
            if text.is_empty() {
                return "Note requires text.".to_string();
            }
            if let Some(dir) = data_dir {
                let note_path = dir.join("notes.txt");
                if let Ok(mut file) = OpenOptions::new().create(true).append(true).open(&note_path) {
                    let _ = writeln!(file, "{}", text);
                    return format!("Saved note: '{}'", text);
                }
            }
            format!("Recorded note: '{}'", text)
        }
        "alarm" => {
            let hour = args.get("hour").and_then(|v| v.as_i64()).unwrap_or(0);
            let minute = args.get("minute").and_then(|v| v.as_i64()).unwrap_or(0);
            let msg = args.get("message").and_then(|v| v.as_str()).unwrap_or("Alarm");
            format!("Alarm set for {:02}:{:02} ({})", hour, minute, msg)
        }
        "call_contact" => {
            let target = args.get("name_or_number").and_then(|v| v.as_str()).unwrap_or("");
            format!("Calling {}", target)
        }
        "send_sms" => {
            let target = args.get("recipient").and_then(|v| v.as_str()).unwrap_or("");
            let msg = args.get("message").and_then(|v| v.as_str()).unwrap_or("");
            format!("SMS sent to {}: '{}'", target, msg)
        }
        "whatsapp" => {
            let target = args.get("name_or_number").and_then(|v| v.as_str()).unwrap_or("");
            let msg = args.get("message").and_then(|v| v.as_str()).unwrap_or("");
            format!("WhatsApp prepared for {}: '{}'", target, msg)
        }
        "play_music" => {
            let query = args.get("query").and_then(|v| v.as_str()).unwrap_or("");
            format!("Playing '{}' on Spotify", query)
        }
        _ => format!("Unknown tool: {}", name),
    }
}
