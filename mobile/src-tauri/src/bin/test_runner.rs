use std::path::PathBuf;

#[path = "../brain.rs"]
mod brain;
#[path = "../hands.rs"]
mod hands;
#[path = "../loop_engine.rs"]
mod loop_engine;

#[tokio::main]
async fn main() {
    println!("=== Testing Piko Mobile Agent Pipeline ===");

    let client = brain::BrainClient::new(
        "http://127.0.0.1:11434".into(),
        "qwen3:4b".into(),
    );

    let test_prompts = vec![
        "What time is it right now?",
        "Add buy milk to my notes",
        "Set an alarm for 7:30 in the morning",
        "Play Bohemian Rhapsody on Spotify",
        "Call mom",
        "Send an SMS to Alice saying I will be there in 5 minutes",
    ];

    let data_dir = Some(PathBuf::from("./data"));

    for prompt in test_prompts {
        println!("\nUser Prompt: \"{}\"", prompt);
        match loop_engine::run_turn(&client, prompt, data_dir.clone()).await {
            Ok(reply) => {
                println!("Piko: {}", reply);
            }
            Err(e) => {
                eprintln!("Error executing turn: {}", e);
            }
        }
    }
}
