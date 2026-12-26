use serde::Deserialize;
use serde_json::Value;
use crate::{Error, Result};

// Stylization-limits contract thresholds. Delivery keeps them as the marker and
// streaming release boundaries; nothing here reaches the network anymore.
pub(crate) const MINIMUM: usize = 60;
pub(crate) const MAXIMUM: usize = 10000;

crate::features::dto::dto!(ProcessingLimits {
    minimum_characters: usize,
    maximum_characters: usize,
    maximum_processing_seconds: u64,
    stop_tail_milliseconds: u64
});

pub(crate) fn processing_limits() -> ProcessingLimits {
    ProcessingLimits {
        stop_tail_milliseconds: crate::recording_controls::STOP_TAIL_NANOS / 1_000_000,
        minimum_characters: MINIMUM,
        maximum_characters: MAXIMUM,
        maximum_processing_seconds: crate::dictation_timing::deadline(MAXIMUM) / 1000,
    }
}

#[derive(Deserialize)]
#[serde(
    tag = "kind",
    rename_all = "camelCase",
    rename_all_fields = "camelCase",
    deny_unknown_fields
)]
pub(crate) enum Command {
    Recording {
        facts: crate::recording_plan::Facts,
    },
    Transcript {
        state: Option<crate::transcript_flow::State>,
        deferred: bool,
        event: crate::transcript_flow::Event,
    },
    Delivery {
        command: crate::dictation_delivery::Command,
    },
    Constants,
}

/// This local protocol runs before any I/O and never performs any.
/// Its continuation contains only decisions/counts; dictated text is not retained.
pub(crate) fn evaluate(command: Command) -> Result<Value> {
    match command {
        Command::Recording { facts } => crate::recording_plan::evaluate(facts),
        Command::Transcript { state, deferred, event } => crate::transcript_flow::transition(state, deferred, event),
        Command::Delivery { command } => crate::dictation_delivery::evaluate(command),
        Command::Constants => serde_json::to_value(processing_limits()).map_err(|_| Error::InvalidRequest),
    }
}
