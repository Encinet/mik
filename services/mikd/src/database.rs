//! Initialize empty stores and admit only the format supported by this daemon.
use tokio_rusqlite::rusqlite::{self, Connection, TransactionBehavior};

pub(crate) fn open_current<E: From<rusqlite::Error>>(
    db: &mut Connection,
    expected: (i32, i32),
    create: impl FnOnce(&Connection) -> Result<(), E>,
    incompatible: E,
) -> Result<(), E> {
    let tx = db.transaction_with_behavior(TransactionBehavior::Immediate)?;
    let header = tx.query_row(
        "SELECT application_id, user_version FROM pragma_application_id(), pragma_user_version()",
        [],
        |row| Ok((row.get(0)?, row.get(1)?)),
    )?;
    if header == (0, 0)
        && !tx
            .prepare("SELECT 1 FROM sqlite_schema LIMIT 1")?
            .exists([])?
    {
        create(&tx)?;
        tx.pragma_update(None, "application_id", expected.0)?;
        tx.pragma_update(None, "user_version", expected.1)?;
    } else if header != expected {
        return Err(incompatible);
    }
    tx.commit()?;
    Ok(())
}
