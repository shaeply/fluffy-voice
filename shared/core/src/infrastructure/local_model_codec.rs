//! Current local scalar codecs. Platforms supply syntax/clock facts; Core owns
//! defaults. No storage, authority or network effects.
use crate::{Error,Result};
use serde_json::{json,Value};
pub(crate) fn evaluate(c:Value)->Result<Value> {
    let value=c["value"].as_str().unwrap_or("");
    let kind=c["kind"].as_str().ok_or(Error::InvalidRequest)?;
    let (known,fallback):(&[&str],&str)=match kind {
        "theme"=>(&["light","dark","amoled","system"],"system"),
        "marker"=>(&["off","microphone","text"],"off"),
        _=>return Err(Error::InvalidRequest),
    };
    let canonical=if known.contains(&value) {value} else {fallback};
    Ok(json!({"value":canonical}))
}
