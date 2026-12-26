use crate::{Error, Result};
use serde_json::{json, Value};

#[path="commands/model.rs"]
mod model;
use model::BusinessCommand;

fn evaluate(command: BusinessCommand) -> Result<Value> {
    match command {
        BusinessCommand::DictationPreflight { command } => crate::dictation_plan::evaluate(command),
        BusinessCommand::Dictionary { command } => crate::dictionary::evaluate(command),
        BusinessCommand::StatisticsLedger { command } => crate::statistics_ledger::evaluate(command),
        BusinessCommand::LocalModelCodec { command } => crate::local_model_codec::evaluate(command),
    }
}

pub fn evaluate_business_command(input: &str) -> String {
    // Journals and local transcript rules share the bounded native envelope.
    let result = if input.len() > 8 * 1024 * 1024 {
        Err(Error::ResponseTooLarge)
    } else {
        serde_json::from_str(input)
            .map_err(|_| {
                if input.len() > 524_288 {
                    Error::ResponseTooLarge
                } else {
                    Error::InvalidRequest
                }
            })
            .and_then(|command: BusinessCommand| {
                let large_local_payload = matches!(
                    &command,
                    BusinessCommand::StatisticsLedger { .. }
                        | BusinessCommand::Dictionary { .. }
                        | BusinessCommand::DictationPreflight {
                            command: crate::dictation_plan::Command::Delivery { .. }
                        }
                );
                if input.len() > 524_288 && !large_local_payload {
                    Err(Error::ResponseTooLarge)
                } else {
                    evaluate(command)
                }
            })
    };
    match result {
        Ok(value) => json!({"result": value}),
        Err(error) => json!({"error": error.code(), "status": error.http_status()}),
    }
    .to_string()
}
