use crate::brain::{BrainClient, ChatMessage};
use crate::hands;
use serde_json::json;
use std::path::PathBuf;

const SYSTEM_PROMPT: &str = "\
/no_think \
You are piko, a fast local voice AI assistant on mobile. \
Reply concisely in one or two short spoken sentences. \
Call a tool only when explicitly required. Call at most one tool. \
Available tools: clock, note, alarm, call_contact, send_sms, whatsapp, play_music. \
When the user wants to play music or Spotify, call play_music. \
When the user asks to call someone, call call_contact. \
When the user wants to text or message, call send_sms or whatsapp.";

pub async fn run_turn(
    brain: &BrainClient,
    user_prompt: &str,
    data_dir: Option<PathBuf>,
) -> Result<String, String> {
    let mut messages = vec![
        ChatMessage {
            role: "system".into(),
            content: Some(SYSTEM_PROMPT.into()),
            tool_calls: None,
            tool_name: None,
        },
        ChatMessage {
            role: "user".into(),
            content: Some(user_prompt.into()),
            tool_calls: None,
            tool_name: None,
        },
    ];

    let schemas = hands::get_schemas();
    let first = brain.reply(&messages, schemas.clone()).await?;

    if first.tool.is_none() {
        return Ok(if first.text.is_empty() {
            "I have nothing to say.".to_string()
        } else {
            first.text
        });
    }

    let tool_name = first.tool.unwrap();
    let tool_args = first.args.unwrap_or(json!({}));
    let result = hands::execute_tool(&tool_name, &tool_args, data_dir);

    messages.push(ChatMessage {
        role: "assistant".into(),
        content: Some(first.text),
        tool_calls: Some(json!([{
            "function": {
                "name": tool_name,
                "arguments": tool_args
            }
        }])),
        tool_name: None,
    });

    messages.push(ChatMessage {
        role: "tool".into(),
        content: Some(result.clone()),
        tool_calls: None,
        tool_name: Some(tool_name),
    });

    match brain.reply(&messages, schemas).await {
        Ok(second) => {
            if second.text.is_empty() {
                Ok(result)
            } else {
                Ok(second.text)
            }
        }
        Err(_) => Ok(result),
    }
}
