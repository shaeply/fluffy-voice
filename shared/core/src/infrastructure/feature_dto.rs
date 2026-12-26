//! DTO declarations shared by rules and views.
#[macro_export]
macro_rules! feature_dto {
    ($name:ident { $($field:ident: $ty:ty),* $(,)? }) => {
        #[derive(Clone, Debug, serde::Deserialize, serde::Serialize, PartialEq, Eq)]
        #[serde(rename_all = "camelCase", deny_unknown_fields)]
        #[allow(non_snake_case)]
        pub struct $name { $(pub $field: $ty),* }
    };
}
pub use crate::feature_dto as dto;
