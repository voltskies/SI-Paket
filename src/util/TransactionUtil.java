package util;

import exception.DatabaseException;

import java.sql.Connection;
import java.sql.SQLException;

public class TransactionUtil {

    @FunctionalInterface
    public interface TransactionCallback {
        void execute(Connection conn) throws SQLException;
    }

    public static void executeInTransaction(Connection conn, TransactionCallback callback) {
        try {
            conn.setAutoCommit(false);
            try {
                callback.execute(conn);
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw new DatabaseException("Transaksi gagal: " + e.getMessage(), e);
            } catch (RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new DatabaseException("Gagal menyiapkan transaksi: " + e.getMessage(), e);
        } finally {
            try {
                conn.setAutoCommit(true);
            } catch (SQLException e) {
                // ignore restore failure
            }
        }
    }
}
