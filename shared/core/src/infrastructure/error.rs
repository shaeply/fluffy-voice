use std::fmt;

pub type Result<T> = std::result::Result<T, Error>;

/// No server body, URL, credential, user text or OS error enters diagnostics.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Error {
    StorageUnavailable,
    StorageInvalid,
    InvalidResponse,
    InvalidRequest,
    ResponseTooLarge,
    Http(u16),
}

impl Error {
    pub fn code(self) -> &'static str {
        match self {
            Self::StorageUnavailable => "account_storage_unavailable",
            Self::StorageInvalid => "account_storage_invalid",
            Self::InvalidResponse => "account_invalid_response",
            Self::InvalidRequest => "account_invalid_request",
            Self::ResponseTooLarge => "account_response_too_large",
            Self::Http(_) => "account_http_error",
        }
    }

    pub fn http_status(self) -> Option<u16> {
        match self {
            Self::Http(status) => Some(status),
            _ => None,
        }
    }
}

impl fmt::Display for Error {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(self.code())
    }
}

impl std::error::Error for Error {}
