package controller.auth;

import com.sun.net.httpserver.HttpExchange;
import controller.BaseController;
import controller.Manajemen;
import dto.AuthRequest;
import dto.AuthResponse;
import dto.ErrorResponse;
import dto.UserProfileResponse;
import exception.AuthException;
import exception.ConflictException;
import exception.ForbiddenException;
import exception.NotFoundException;
import exception.ValidationException;
import filter.AuthFilter;
import io.jsonwebtoken.Claims;
import model.Pengguna.Pengguna;
import model.Pengguna.User;
import model.Pengguna.PetugasGudang;
import model.Pengguna.Kurir;
import util.HttpUtil;
import util.JsonUtil;
import util.JwtUtil;

import java.io.IOException;
import java.util.List;

public class AuthController extends BaseController {

    private final Manajemen manajemen = Manajemen.getInstance();

    @Override
    protected void handleInternal(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();

        switch (method) {
            case "POST":
                if ("/api/auth/register".equals(path)) {
                    register(exchange);
                } else if ("/api/auth/login".equals(path)) {
                    login(exchange);
                } else if ("/api/auth/logout".equals(path)) {
                    logout(exchange);
                } else {
                    sendResponse(exchange, 404, new ErrorResponse("Endpoint tidak ditemukan", 404));
                }
                break;
            case "GET":
                if ("/api/users/profile".equals(path)) {
                    profile(exchange);
                } else {
                    sendResponse(exchange, 404, new ErrorResponse("Endpoint tidak ditemukan", 404));
                }
                break;
            case "OPTIONS":
                handleOptions(exchange);
                break;
            default:
                sendResponse(exchange, 405, new ErrorResponse("Method tidak diizinkan", 405));
        }
    }

    public void register(HttpExchange exchange) throws IOException {
        AuthRequest req = HttpUtil.readAndParseBody(exchange, AuthRequest.class);
        if (req == null || req.getEmail() == null || req.getPassword() == null || req.getRole() == null) {
            throw new ValidationException("Email, password, dan role wajib diisi");
        }

        String role = req.getRole();
        if (!List.of("User", "PetugasGudang", "Kurir").contains(role)) {
            throw new ValidationException("Role tidak valid: User, PetugasGudang, atau Kurir");
        }

        if ("User".equals(role) && (req.getNoTelp() == null || req.getNoTelp().isEmpty())) {
            throw new ValidationException("no_telp wajib diisi untuk role User");
        }
        if ("PetugasGudang".equals(role) && (req.getLokasiPos() == null || req.getLokasiPos().isEmpty())) {
            throw new ValidationException("lokasi_pos wajib diisi untuk role PetugasGudang");
        }
        if ("Kurir".equals(role) && (req.getPlatKendaraan() == null || req.getPlatKendaraan().isEmpty())) {
            throw new ValidationException("plat_kendaraan wajib diisi untuk role Kurir");
        }

        model.Pengguna.Pengguna existingUser = manajemen.findByEmail(req.getEmail());
        if (existingUser != null) {
            throw new ConflictException("Email sudah terdaftar");
        }

        int idPengguna;
        if ("User".equals(role)) {
            var user = new model.Pengguna.User(req.getNamaLengkap(), req.getEmail(), req.getPassword(), req.getNoTelp());
            idPengguna = manajemen.register(user);
        } else if ("PetugasGudang".equals(role)) {
            var pg = new model.Pengguna.PetugasGudang(req.getNamaLengkap(), req.getEmail(), req.getPassword(), req.getLokasiPos());
            idPengguna = manajemen.register(pg);
        } else {
            var kurir = new model.Pengguna.Kurir(req.getNamaLengkap(), req.getEmail(), req.getPassword(), req.getPlatKendaraan());
            idPengguna = manajemen.register(kurir);
        }

        if (idPengguna <= 0) {
            throw new exception.InternalException("Gagal mendaftarkan pengguna");
        }

        String token = util.JwtUtil.generateToken(idPengguna, req.getEmail(), role);
        sendResponse(exchange, 201, new AuthResponse(true, "Registrasi berhasil", token, role, idPengguna, req.getNamaLengkap(), req.getEmail()));
    }

    public void login(HttpExchange exchange) throws IOException {
        AuthRequest req = HttpUtil.readAndParseBody(exchange, AuthRequest.class);
        if (req == null || req.getEmail() == null || req.getPassword() == null) {
            throw new ValidationException("Email dan password wajib diisi");
        }

        model.Pengguna.Pengguna user = manajemen.login(req.getEmail(), req.getPassword());
        if (user == null) {
            throw new AuthException("Email atau password salah");
        }

        String token = util.JwtUtil.generateToken(user.getIdPengguna(), user.getEmail(), user.getRole());
        sendResponse(exchange, 200, new AuthResponse(true, "Login berhasil", token, user.getRole(), user.getIdPengguna(), user.getNamaLengkap(), user.getEmail()));
    }

    public void logout(HttpExchange exchange) throws IOException {
        sendResponse(exchange, 200, new AuthResponse(true, "Logout berhasil (hapus token di client)", null, null, 0, null, null));
    }

    public void profile(HttpExchange exchange) throws IOException {
        String authHeader = exchange.getRequestHeaders().getFirst("Authorization");
        Claims claims = filter.AuthFilter.extractClaims(authHeader);
        if (claims == null) {
            throw new AuthException("Token tidak valid atau tidak ada");
        }

        int userId = JwtUtil.getUserId(claims);
        Pengguna user = manajemen.findById(userId);
        if (user == null) {
            throw new NotFoundException("Pengguna tidak ditemukan");
        }

        Pengguna fullUser = manajemen.findWithRole(userId);
        if (fullUser == null) {
            throw new NotFoundException("Pengguna tidak ditemukan");
        }
        UserProfileResponse response = new UserProfileResponse();
        response.setIdPengguna(fullUser.getIdPengguna());
        response.setNamaLengkap(fullUser.getNamaLengkap());
        response.setEmail(fullUser.getEmail());
        response.setRole(fullUser.getRole());

        if (fullUser instanceof User) {
            response.setNoTelp(((User) fullUser).getNoTelepon());
        } else if (fullUser instanceof PetugasGudang) {
            response.setLokasiPos(((PetugasGudang) fullUser).getLokasiPos());
        } else if (fullUser instanceof Kurir) {
            Kurir kurir = (Kurir) fullUser;
            response.setPlatKendaraan(kurir.getPlatKendaraan());
            response.setStatusKetersediaan(kurir.isStatusKetersediaan());
        }

        sendResponse(exchange, 200, response);
    }
}