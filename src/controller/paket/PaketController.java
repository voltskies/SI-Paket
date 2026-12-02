package controller.paket;

import com.sun.net.httpserver.HttpExchange;
import controller.BaseController;
import controller.Manajemen;
import dto.CekOngkirRequest;
import dto.CekOngkirResponse;
import dto.ErrorResponse;
import dto.PaketResponse;
import exception.AuthException;
import exception.ForbiddenException;
import exception.NotFoundException;
import exception.ValidationException;
import filter.AuthFilter;
import model.Paket.Paket;
import model.Paket.PaketExpress;
import model.Paket.PaketReguler;
import util.HttpUtil;
import util.JwtUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class PaketController extends BaseController {

    private final Manajemen manajemen = Manajemen.getInstance();

    @Override
    protected void handleInternal(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();

        switch (method) {
            case "POST":
                if ("/api/paket/cek-ongkir".equals(path)) {
                    cekOngkir(exchange);
                } else if ("/api/paket".equals(path)) {
                    createPaket(exchange);
                } else {
                    sendResponse(exchange, 404, new ErrorResponse("Endpoint tidak ditemukan", 404));
                }
                break;
            case "GET":
                if ("/api/paket/saya".equals(path)) {
                    getPaketSaya(exchange);
                } else if (path.startsWith("/api/paket/")) {
                    getPaketByResi(exchange);
                } else {
                    sendResponse(exchange, 404, new ErrorResponse("Endpoint tidak ditemukan", 404));
                }
                break;
            case "PATCH":
                if (path.matches("^/api/paket/[^/]+/konfirmasi-terima$")) {
                    konfirmasiTerima(exchange);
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

    private String requireRole(HttpExchange exchange, String expectedRole) {
        String authHeader = exchange.getRequestHeaders().getFirst("Authorization");
        io.jsonwebtoken.Claims claims = filter.AuthFilter.extractClaims(authHeader);
        if (claims == null) {
            throw new AuthException("Token tidak valid atau tidak ada");
        }
        String role = JwtUtil.getRole(claims);
        if (expectedRole != null && !expectedRole.equalsIgnoreCase(role)) {
            throw new ForbiddenException("Hanya " + expectedRole + " yang dapat mengakses");
        }
        return role;
    }

    public void cekOngkir(HttpExchange exchange) throws IOException {
        CekOngkirRequest req = HttpUtil.readAndParseBody(exchange, CekOngkirRequest.class);
        if (req == null || req.getBeratKg() <= 0 || req.getJenisPaket() == null) {
            throw new ValidationException("Berat kg dan jenis paket wajib diisi");
        }
        if (!"Express".equalsIgnoreCase(req.getJenisPaket()) && !"Reguler".equalsIgnoreCase(req.getJenisPaket())) {
            throw new ValidationException("Jenis paket tidak valid: Reguler atau Express");
        }

        CekOngkirResponse response = new CekOngkirResponse();
        if ("Express".equalsIgnoreCase(req.getJenisPaket())) {
            PaketExpress express = new PaketExpress();
            express.setBeratKg(req.getBeratKg());
            response.setTarifDasar(express.getTarifDasar());
            response.setBiayaPrioritas(express.getBiayaPrioritas());
            response.setTotalBiaya(express.hitungOngkir());
            response.setEstimasiHari(express.getEstimasiHari());
            response.setDetailLayanan("Express");
        } else {
            PaketReguler reguler = new PaketReguler();
            reguler.setBeratKg(req.getBeratKg());
            response.setTarifDasar(reguler.getTarifDasar());
            response.setBiayaPrioritas(0);
            response.setTotalBiaya(reguler.hitungOngkir());
            response.setEstimasiHari(reguler.getEstimasiHari());
            response.setDetailLayanan("Reguler");
        }

        sendResponse(exchange, 200, response);
    }

    public void createPaket(HttpExchange exchange) throws IOException {
        String authHeader = exchange.getRequestHeaders().getFirst("Authorization");
        io.jsonwebtoken.Claims claims = filter.AuthFilter.extractClaims(authHeader);
        if (claims == null) {
            throw new AuthException("Token tidak valid atau tidak ada");
        }

        int userId = util.JwtUtil.getUserId(claims);
        String role = util.JwtUtil.getRole(claims);
        if (!"User".equalsIgnoreCase(role)) {
            throw new ForbiddenException("Hanya User yang dapat membuat paket");
        }

        dto.PaketRequest req = HttpUtil.readAndParseBody(exchange, dto.PaketRequest.class);
        if (req == null || req.getNamaPenerima() == null || req.getAlamatAsal() == null ||
            req.getAlamatTujuan() == null || req.getBeratKg() <= 0) {
            throw new ValidationException("Semua field wajib diisi kecuali id_kurir");
        }

        String noResi = "RESI-" + System.currentTimeMillis();
        Paket paket;
        if ("Express".equalsIgnoreCase(req.getJenisPaket())) {
            paket = new PaketExpress();
        } else {
            paket = new PaketReguler();
        }

        paket.setIdPengguna(userId);
        paket.setNoResi(noResi);
        paket.setNamaPengirim("Pengguna_" + userId);
        paket.setNamaPenerima(req.getNamaPenerima());
        paket.setAlamatAsal(req.getAlamatAsal());
        paket.setAlamatTujuan(req.getAlamatTujuan());
        paket.setBeratKg(req.getBeratKg());
        paket.setJenisPaket(req.getJenisPaket());
        paket.setTarifDasar(paket.getTarifDasar());
        paket.setBiayaPrioritas(paket instanceof PaketExpress ? ((PaketExpress) paket).getBiayaPrioritas() : 0);

        if (!manajemen.tambahPaket(paket)) {
            throw new exception.InternalException("Gagal membuat paket");
        }
        sendResponse(exchange, 201, paketToResponse(paket));
    }

    public void getPaketSaya(HttpExchange exchange) throws IOException {
        String authHeader = exchange.getRequestHeaders().getFirst("Authorization");
        io.jsonwebtoken.Claims claims = filter.AuthFilter.extractClaims(authHeader);
        if (claims == null) {
            throw new AuthException("Token tidak valid atau tidak ada");
        }

        int userId = util.JwtUtil.getUserId(claims);
        String statusFilter = exchange.getRequestURI().getQuery() != null ?
                java.util.Arrays.stream(exchange.getRequestURI().getQuery().split("&"))
                        .filter(s -> s.startsWith("status="))
                        .map(s -> s.substring(7))
                        .findFirst()
                        .orElse(null) : null;

        List<Paket> paketList = manajemen.findByPengguna(userId, statusFilter);
        List<PaketResponse> responses = new ArrayList<>();
        for (Paket p : paketList) {
            responses.add(paketToResponse(p));
        }

        sendResponse(exchange, 200, responses);
    }

    public void getPaketByResi(HttpExchange exchange) throws IOException {
        String authHeader = exchange.getRequestHeaders().getFirst("Authorization");
        io.jsonwebtoken.Claims claims = filter.AuthFilter.extractClaims(authHeader);
        if (claims == null) {
            throw new AuthException("Token tidak valid atau tidak ada");
        }

        String path = exchange.getRequestURI().getPath();
        String resi = path.substring(path.lastIndexOf('/') + 1);
        Paket paket = manajemen.cariPaketByResi(resi);
        if (paket == null) {
            throw new NotFoundException("Paket tidak ditemukan: " + resi);
        }
        sendResponse(exchange, 200, paketToResponse(paket));
    }

    public void konfirmasiTerima(HttpExchange exchange) throws IOException {
        String authHeader = exchange.getRequestHeaders().getFirst("Authorization");
        io.jsonwebtoken.Claims claims = filter.AuthFilter.extractClaims(authHeader);
        if (claims == null) {
            throw new AuthException("Token tidak valid atau tidak ada");
        }

        int userId = util.JwtUtil.getUserId(claims);
        String role = util.JwtUtil.getRole(claims);
        if (!"User".equalsIgnoreCase(role)) {
            throw new ForbiddenException("Hanya User yang dapat mengonfirmasi penerimaan paket");
        }

        String path = exchange.getRequestURI().getPath();
        String[] parts = path.split("/");
        String resi = parts.length >= 5 ? parts[3] : "";
        if (resi.isEmpty()) {
            throw new ValidationException("Nomor resi tidak valid");
        }

        Paket paket = manajemen.cariPaketByResi(resi);
        if (paket == null) {
            throw new NotFoundException("Paket tidak ditemukan: " + resi);
        }
        if (paket.getIdPengguna() != userId) {
            throw new ForbiddenException("Paket ini bukan milik Anda");
        }
        if ("Selesai".equalsIgnoreCase(paket.getStatusTerkini())) {
            throw new ValidationException("Paket sudah dikonfirmasi selesai");
        }

        String lokasi = paket.getAlamatTujuan() != null ? paket.getAlamatTujuan() : "Tujuan";
        boolean success = manajemen.updateStatusPaket(
                resi, "Selesai", userId, lokasi, "Paket dikonfirmasi diterima oleh pengguna");
        if (!success) {
            throw new exception.InternalException("Gagal mengonfirmasi penerimaan paket");
        }

        Paket updated = manajemen.cariPaketByResi(resi);
        sendResponse(exchange, 200, paketToResponse(updated));
    }

    private PaketResponse paketToResponse(Paket paket) {
        PaketResponse response = new PaketResponse();
        response.setNoResi(paket.getNoResi());
        response.setIdPengguna(paket.getIdPengguna());
        response.setIdKurir(paket.getIdKurir());
        response.setNamaPengirim(paket.getNamaPengirim());
        response.setNamaPenerima(paket.getNamaPenerima());
        response.setAlamatAsal(paket.getAlamatAsal());
        response.setAlamatTujuan(paket.getAlamatTujuan());
        response.setBeratKg(paket.getBeratKg());
        response.setStatusTerkini(paket.getStatusTerkini());
        response.setJenisPaket(paket.getJenisPaket());
        response.setTarifDasar(paket.getTarifDasar());
        response.setBiayaPrioritas(paket.getBiayaPrioritas());
        response.setPosTerkini(paket.getPosTerkini());

        if (paket.getKurirPengantar() != null) {
            PaketResponse.KurirResponse kr = new PaketResponse.KurirResponse();
            kr.setIdPengguna(paket.getKurirPengantar().getIdPengguna());
            kr.setNamaLengkap(paket.getKurirPengantar().getNamaLengkap());
            kr.setPlatKendaraan(paket.getKurirPengantar().getPlatKendaraan());
            kr.setStatusKetersediaan(paket.getKurirPengantar().isStatusKetersediaan());
            response.setKurirPengantar(kr);
        }

        return response;
    }
}