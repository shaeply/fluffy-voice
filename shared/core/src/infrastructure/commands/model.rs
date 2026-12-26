use serde::Deserialize;

/// Typed boundary for the offline Android client. Every operation stays local;
/// none of them can create a payment, grant access or reach the network.
#[derive(Deserialize)]
#[serde(
    tag = "operation",
    rename_all = "camelCase",
    rename_all_fields = "camelCase",
    deny_unknown_fields
)]
pub(super) enum BusinessCommand {
    DictationPreflight { command: crate::dictation_plan::Command },
    Dictionary { command: crate::dictionary::Command },
    StatisticsLedger { command: crate::statistics_ledger::Command },
    LocalModelCodec { command: serde_json::Value },
}
