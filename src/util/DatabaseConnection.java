package util;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

public class DatabaseConnection {
    private static final Logger LOGGER = Logger.getLogger(DatabaseConnection.class.getName());

    private static DatabaseConnection instance;
    private Connection connection;
    private volatile boolean connected = false;

    private final String url;
    private final String user;
    private final String password;

    private DatabaseConnection() {
        Properties env = loadEnv();
        
        String dbUrl = env.getProperty("DB_URL");
        if (dbUrl == null || dbUrl.isEmpty()) {
            String host = env.getProperty("DB_HOST", "localhost");
            String port = env.getProperty("DB_PORT", "3306");
            String name = env.getProperty("DB_NAME", "sipaket");
            dbUrl = "jdbc:mysql://" + host + ":" + port + "/" + name;
        } else if (!dbUrl.startsWith("jdbc:")) {
            dbUrl = "jdbc:" + dbUrl;
        }
        
        this.user = env.getProperty("DB_USER", "root");
        this.password = env.getProperty("DB_PASSWORD", "");

        StringBuilder finalUrl = new StringBuilder(dbUrl);
        boolean hasQuery = dbUrl.contains("?");
        boolean isTiDB = dbUrl.contains("tidbcloud") || dbUrl.contains("tiDB") || dbUrl.contains("TiDB");
        
        if (!hasQuery) {
            finalUrl.append("?");
        } else {
            finalUrl.append("&");
        }
        
        if (isTiDB) {
            finalUrl.append("useSSL=true&requireSSL=true&verifyServerCertificate=true&enabledTLSProtocols=TLSv1.2,TLSv1.3");
        } else {
            finalUrl.append("useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true");
        }
        
        this.url = finalUrl.toString();

        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            LOGGER.log(Level.SEVERE, "Driver MySQL tidak ditemukan di classpath", e);
            throw new IllegalStateException("Driver MySQL (com.mysql.cj.jdbc.Driver) tidak ditemukan", e);
        }

        openConnection();
    }

    private void openConnection() {
        try {
            Properties connProps = new Properties();
            connProps.setProperty("user", user);
            connProps.setProperty("password", password);
            connProps.setProperty("connectTimeout", "10000");
            connProps.setProperty("socketTimeout", "10000");
            this.connection = DriverManager.getConnection(url, connProps);
            this.connected = true;
            LOGGER.info("Koneksi database berhasil");
        } catch (SQLException e) {
            this.connected = false;
            LOGGER.log(Level.SEVERE, "Gagal koneksi ke database: " + e.getMessage());
        }
    }

    private Properties loadEnv() {
        Properties props = new Properties();
        
        String dbUrl = System.getenv("DB_URL");
        String dbHost = System.getenv("DB_HOST");
        String dbPort = System.getenv("DB_PORT");
        String dbName = System.getenv("DB_NAME");
        String dbUser = System.getenv("DB_USER");
        String dbPass = System.getenv("DB_PASSWORD");
        String jwtSecret = System.getenv("JWT_SECRET");
        String jwtExp = System.getenv("JWT_EXPIRATION_MS");
        
        if (dbUrl != null) props.setProperty("DB_URL", dbUrl);
        if (dbHost != null) props.setProperty("DB_HOST", dbHost);
        if (dbPort != null) props.setProperty("DB_PORT", dbPort);
        if (dbName != null) props.setProperty("DB_NAME", dbName);
        if (dbUser != null) props.setProperty("DB_USER", dbUser);
        if (dbPass != null) props.setProperty("DB_PASSWORD", dbPass);
        if (jwtSecret != null) props.setProperty("JWT_SECRET", jwtSecret);
        if (jwtExp != null) props.setProperty("JWT_EXPIRATION_MS", jwtExp);
        
        try (InputStream input = Files.newInputStream(Paths.get(".env"))) {
            Properties fileProps = new Properties();
            fileProps.load(input);
            if (dbUrl == null) props.setProperty("DB_URL", fileProps.getProperty("DB_URL", ""));
            if (dbHost == null) props.setProperty("DB_HOST", fileProps.getProperty("DB_HOST", "localhost"));
            if (dbPort == null) props.setProperty("DB_PORT", fileProps.getProperty("DB_PORT", "3306"));
            if (dbName == null) props.setProperty("DB_NAME", fileProps.getProperty("DB_NAME", "sipaket"));
            if (dbUser == null) props.setProperty("DB_USER", fileProps.getProperty("DB_USER", "root"));
            if (dbPass == null) props.setProperty("DB_PASSWORD", fileProps.getProperty("DB_PASSWORD", ""));
            if (jwtSecret == null) props.setProperty("JWT_SECRET", fileProps.getProperty("JWT_SECRET", "default-secret-key-change-me-in-production"));
            if (jwtExp == null) props.setProperty("JWT_EXPIRATION_MS", fileProps.getProperty("JWT_EXPIRATION_MS", "86400000"));
        } catch (IOException e) {
            LOGGER.log(Level.INFO, "File .env tidak ditemukan, menggunakan system env");
        }
        
        return props;
    }

    public static DatabaseConnection getInstance() {
        if (instance == null) {
            synchronized (DatabaseConnection.class) {
                if (instance == null) {
                    instance = new DatabaseConnection();
                }
            }
        }
        return instance;
    }

    public synchronized Connection getConnection() {
        try {
            if (connection == null || connection.isClosed() || !connection.isValid(2)) {
                LOGGER.warning("Koneksi database tidak valid, mencoba reconnect...");
                openConnection();
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Gagal mendapatkan koneksi: " + e.getMessage());
            openConnection();
        }
        return connected ? connection : null;
    }

    public boolean isConnected() {
        return connected;
    }

    public synchronized void closeConnection() {
        try {
            if (connection != null && !connection.isClosed()) {
                connection.close();
                LOGGER.info("Koneksi database ditutup.");
            }
        } catch (SQLException e) {
            LOGGER.log(Level.WARNING, "Error menutup koneksi: " + e.getMessage());
        }
        connected = false;
    }
}
