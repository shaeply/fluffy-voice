//! Shared rules for the offline Android application.
extern crate self as govorun_core;
/// Product name displayed by native integration surfaces.
pub const PRODUCT_NAME: &str = include_str!("../resources/product-name.txt").trim_ascii_end();
/// Typed feature DTOs shared by rules and views.
pub mod features;
/// Shared benchmark protocol models and rules.
#[path="diagnostics/benchmark_protocol.rs"]
pub mod benchmark_protocol;
/// Shared dictation preflight models, rules and operations.
#[path="dictation/dictation_plan.rs"]
mod dictation_plan;
/// Shared dictation delivery models, rules and operations.
#[path="dictation/dictation_delivery.rs"]
mod dictation_delivery;
/// Shared dictation timing models and rules.
#[path="dictation/dictation_timing.rs"]
mod dictation_timing;
/// Shared recording controls models, rules and operations.
#[path="dictation/recording_controls.rs"]
mod recording_controls;
/// Shared recording plan models, rules and operations.
#[path="dictation/recording_plan.rs"]
mod recording_plan;
/// Shared transcript flow models, rules and operations.
#[path="dictation/transcript_flow.rs"]
mod transcript_flow;
/// Shared dictionary models, rules and operations.
#[path="dictionary/dictionary.rs"]
mod dictionary;
/// Shared dictionary document models, rules and operations.
#[path="dictionary/dictionary_document.rs"]
mod dictionary_document;
/// Shared dictionary regex models and rules.
#[path="dictionary/dictionary_regex.rs"]
mod dictionary_regex;
/// Shared dictionary replacement models, rules and operations.
#[path="dictionary/dictionary_replacement.rs"]
mod dictionary_replacement;
/// Shared dictionary repository models, rules and port-facing operations.
#[path="dictionary/dictionary_repository.rs"]
pub mod dictionary_repository;
/// Shared dictionary storage models, rules and operations.
#[path="dictionary/dictionary_storage.rs"]
mod dictionary_storage;
/// Shared dictionary voice models, rules and operations.
#[path="dictionary/dictionary_voice.rs"]
mod dictionary_voice;
/// Shared error models and codes.
#[path="infrastructure/error.rs"]
mod error;
/// Shared local model codec models, rules and operations.
#[path="infrastructure/local_model_codec.rs"]
mod local_model_codec;
/// Shared statistics continuity models, rules and operations.
#[path="statistics/statistics_continuity.rs"]
mod statistics_continuity;
/// Shared statistics ledger models, rules and operations.
#[path="statistics/statistics_ledger.rs"]
mod statistics_ledger;
/// Shared statistics ledger model models, rules and operations.
#[path="statistics/statistics_ledger_model.rs"]
mod statistics_ledger_model;
/// Shared statistics persistence models, rules and operations.
#[path="statistics/statistics_persistence.rs"]
mod statistics_persistence;
/// Shared statistics recovery models, rules and operations.
#[path="statistics/statistics_recovery.rs"]
mod statistics_recovery;
/// Shared statistics repository models, rules and port-facing operations.
#[path="statistics/statistics_repository.rs"]
pub mod statistics_repository;
/// Shared statistics sync models, rules and port-facing operations.
#[path="statistics/statistics_sync.rs"]
mod statistics_sync;
/// Shared store ports models, rules and operations.
#[path="infrastructure/store_ports.rs"]
mod store_ports;

#[path="infrastructure/commands.rs"]
mod commands;

pub use error::{Error, Result};
pub use store_ports::{Document, DocumentStore, SecretStore, StoreError, StoreResult};

pub use commands::evaluate_business_command;

pub type Future<'a, T> = std::pin::Pin<Box<dyn std::future::Future<Output = T> + Send + 'a>>;
