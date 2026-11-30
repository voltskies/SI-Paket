package util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import exception.AuthException;
import exception.InternalException;

import java.security.Key;
import java.util.Date;
import java.util.Properties;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.logging.Level;
import java.util.logging.Logger;

public class JwtUtil {
    private static final Logger LOGGER = Logger.getLogger(JwtUtil.class.getName());
    private static final String JWT_SECRET;
    private static final long JWT_EXPIRATION_MS;
    private static final Key SECRET_KEY;

    static {
        Properties env = new Properties();
        
        String jwtSecret = System.getenv("JWT_SECRET");
        String jwtExp = System.getenv("JWT_EXPIRATION_MS");
        
        if (jwtSecret != null) env.setProperty("JWT_SECRET", jwtSecret);
        if (jwtExp != null) env.setProperty("JWT_EXPIRATION_MS", jwtExp);
        
        try (InputStream input = Files.newInputStream(java.nio.file.Path.of(".env"))) {
            Properties fileProps = new Properties();
            fileProps.load(input);
            if (jwtSecret == null) env.setProperty("JWT_SECRET", fileProps.getProperty("JWT_SECRET", "default-secret-key-change-me-in-production"));
            if (jwtExp == null) env.setProperty("JWT_EXPIRATION_MS", fileProps.getProperty("JWT_EXPIRATION_MS", "86400000"));
        } catch (Exception e) {
            LOGGER.log(Level.INFO, "File .env tidak ditemukan, menggunakan system env");
        }
        
        String secret = env.getProperty("JWT_SECRET", "defaultSecretKey");
        JWT_SECRET = secret;
        
        String expirationStr = env.getProperty("JWT_EXPIRATION_MS", "86400000");
        long expiration;
        try {
            expiration = Long.parseLong(expirationStr.trim());
            if (expiration <= 0) {
                throw new IllegalArgumentException("JWT_EXPIRATION_MS harus positif");
            }
        } catch (NumberFormatException e) {
            throw new IllegalStateException("JWT_EXPIRATION_MS tidak valid (harus angka milidetik): '" + expirationStr + "'", e);
        }
        JWT_EXPIRATION_MS = expiration;
        
        SECRET_KEY = Keys.hmacShaKeyFor(JWT_SECRET.getBytes());
    }

    public static String generateToken(int userId, String email, String role) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + JWT_EXPIRATION_MS);

        return Jwts.builder()
                .setSubject(String.valueOf(userId))
                .claim("email", email)
                .claim("role", role)
                .setIssuedAt(now)
                .setExpiration(expiry)
                .signWith(SECRET_KEY)
                .compact();
    }

    public static Claims validateToken(String token) {
        try {
            return Jwts.parser()
                    .setSigningKey(SECRET_KEY)
                    .build()
                    .parseClaimsJws(token)
                    .getBody();
        } catch (Exception e) {
            LOGGER.log(Level.FINE, "Token tidak valid: " + e.getMessage());
            return null;
        }
    }

    public static int getUserId(Claims claims) {
        if (claims == null) {
            throw new AuthException("Claims token tidak valid (null)");
        }
        String sub = claims.getSubject();
        if (sub == null) {
            throw new AuthException("Token tidak berisi subject (user ID)");
        }
        try {
            return Integer.parseInt(sub);
        } catch (NumberFormatException e) {
            throw new AuthException("Subject token bukan angka yang valid: " + sub);
        }
    }

    public static String getEmail(Claims claims) {
        if (claims == null) return null;
        return claims.get("email", String.class);
    }

    public static String getRole(Claims claims) {
        if (claims == null) return null;
        return claims.get("role", String.class);
    }

    public static boolean isExpired(Claims claims) {
        if (claims == null) return true;
        return claims.getExpiration().before(new Date());
    }
}