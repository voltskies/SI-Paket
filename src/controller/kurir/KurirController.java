package controller.kurir;

import com.sun.net.httpserver.HttpExchange;
import controller.BaseController;
import controller.Manajemen;
import dto.ErrorResponse;
import dto.KurirResponse;
import dto.PaketRequest;
import dto.PaketResponse;
import exception.AuthException;
import exception.ForbiddenException;
import exception.NotFoundException;
import exception.ValidationException;
import filter.AuthFilter;
import model.Paket.Paket;
import model.Pengguna.Kurir;
import util.HttpUtil;
import util.JwtUtil;

import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;

public class KurirController extends BaseController {

    private final Manajemen manajemen = Manajemen.getInstance();

    @Override
    protected void handleInternal(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();

        if ("OPTIONS".equals(method)) {
            handleOptions(exchange);
            return;
        }
        if ("/api/kurir".equals(path) && "GET".equals(method)) {
            getKurirTersedia(exchange);
        } else if ("/api/kurir/tugas".equals(path) && "GET".equals(method)) {
            getTugasKurir(exchange);
        } else if ("/api/kurir/ketersediaan".equals(path) && "PATCH".equals(method)) {
            updateKetersediaan(exchange);
        } else if (path.startsWith("/api/kurir/paket/")) {
            handlePaketDetail(exchange, path, method);
        } else {
            sendResponse(exchange, 404, new ErrorResponse("Endpoint tidak ditemukan", 404));
        }
    }

    private int requireKurirAuth(HttpExchange exchange) {
        String authHeader = exchange.getRequestHeaders().getFirst("Authorization");
        io.jsonwebtoken.Claims claims = filter.AuthFilter.extractClaims(authHeader);
        if (claims == null) {
            throw new AuthException("Token tidak valid atau tidak ada");
        }
        if (!"Kurir".equalsIgnoreCase(util.JwtUtil.getRole(claims))) {
            throw new ForbiddenException("Hanya Kurir yang dapat mengakses");
        }
        return util.JwtUtil.getUserId(claims);
    }

    private int requireGudangAuth(HttpExchange exchange) {
        String authHeader = exchange.getRequestHeaders().getFirst("Authorization");
        io.jsonwebtoken.Claims claims = filter.AuthFilter.extractClaims(authHeader);
        if (claims == null) {
            throw new AuthException("Token tidak valid atau tidak ada");
        }
        if (!"PetugasGudang".equalsIgnoreCase(util.JwtUtil.getRole(claims))) {
            throw new ForbiddenException("Hanya PetugasGudang yang dapat mengakses");
        }
        return util.JwtUtil.getUserId(claims);
    }

    public void getKurirTersedia(HttpExchange exchange) throws IOException {
        requireGudangAuth(exchange);

        List<Kurir> kurirList = manajemen.getDaftarKurirTersedia();
        List<KurirResponse> responses = kurirList.stream().map(k -> new KurirResponse(
                k.getIdPengguna(), k.getNamaLengkap(), k.getEmail(), k.getPlatKendaraan(), k.isStatusKetersediaan()
        )).collect(Collectors.toList());
        sendResponse(exchange, 200, responses);
    }

    public void getTugasKurir(HttpExchange exchange) throws IOException {
        int kurirId = requireKurirAuth(exchange);
        String statusFilter = exchange.getRequestURI().getQuery() != null ?
                java.util.Arrays.stream(exchange.getRequestURI().getQuery().split("&"))
                        .filter(s -> s.startsWith("status="))
                        .map(s -> s.substring(7))
                        .findFirst()
                        .orElse(null) : null;

        List<Paket> paketList = manajemen.getPaketByKurir(kurirId, statusFilter);
        List<PaketResponse> responses = paketList.stream().map(this::paketToResponse).collect(Collectors.toList());
        sendResponse(exchange, 200, responses);
    }

    public void updateKetersediaan(HttpExchange exchange) throws IOException {
        int kurirId = requireKurirAuth(exchange);
        dto.PaketRequest req = HttpUtil.readAndParseBody(exchange, dto.PaketRequest.class);
        if (req == null || req.getStatusKetersediaan() == null) {
            throw new ValidationException("Field status_ketersediaan wajib diisi");
        }

        boolean success = manajemen.updateKurirAvailability(kurirId, req.getStatusKetersediaan());
        if (!success) {
            throw new exception.InternalException("Gagal update ketersediaan");
        }
        sendResponse(exchange, 200, new KurirResponse(kurirId, "Kurir", "", "", req.getStatusKetersediaan()));
    }

    private void handlePaketDetail(HttpExchange exchange, String path, String method) throws IOException {
        String[] parts = path.split("/");
        if (parts.length < 5) {
            throw new ValidationException("Format path tidak valid");
        }
        String resi = parts[4];
        String action = parts.length > 5 ? parts[5] : "";

        int kurirId = requireKurirAuth(exchange);

        if ("terima".equals(action) && "PATCH".equals(method)) {
            terimaTugas(exchange, resi, kurirId);
        } else if ("lokasi".equals(action) && "POST".equals(method)) {
            updateLokasi(exchange, resi, kurirId);
        } else if ("selesai".equals(action) && "PATCH".equals(method)) {
            selesaikanPengiriman(exchange, resi, kurirId);
        } else {
            sendResponse(exchange, 404, new ErrorResponse("Endpoint tidak ditemukan", 404));
        }
    }

    private void terimaTugas(HttpExchange exchange, String resi, int kurirId) throws IOException {
        dto.PaketRequest req = HttpUtil.readAndParseBody(exchange, dto.PaketRequest.class);
        String lokasi = req != null ? req.getLokasiUpdate() : "Diambil";

        boolean success = manajemen.updateStatusPaket(resi, "Sedang Diantar Kurir", kurirId, lokasi, "Paket diambil oleh kurir");
        if (!success) {
            throw new NotFoundException("Paket tidak ditemukan atau tidak ditugaskan ke kurir ini: " + resi);
        }
        Paket paket = manajemen.cariPaketByResi(resi);
        sendResponse(exchange, 200, paketToResponse(paket));
    }

    private void updateLokasi(HttpExchange exchange, String resi, int kurirId) throws IOException {
        dto.PaketRequest req = HttpUtil.readAndParseBody(exchange, dto.PaketRequest.class);
        if (req == null || req.getLokasiUpdate() == null) {
            throw new ValidationException("Field lokasi_update wajib diisi");
        }

        String deskripsi = req.getDeskripsiStatus() != null ? req.getDeskripsiStatus() : "Update lokasi kurir";
        boolean success = manajemen.updateStatusPaket(resi, "Sedang Diantar Kurir", kurirId, req.getLokasiUpdate(), deskripsi);
        if (!success) {
            throw new NotFoundException("Paket tidak ditemukan: " + resi);
        }
        Paket paket = manajemen.cariPaketByResi(resi);
        sendResponse(exchange, 200, paketToResponse(paket));
    }

    private void selesaikanPengiriman(HttpExchange exchange, String resi, int kurirId) throws IOException {
        dto.PaketRequest req = HttpUtil.readAndParseBody(exchange, dto.PaketRequest.class);
        String lokasi = req != null && req.getLokasiUpdate() != null ? req.getLokasiUpdate() : "Tujuan";
        String deskripsi = req != null && req.getDeskripsiStatus() != null ? req.getDeskripsiStatus() : "Paket diterima oleh penerima";

        boolean success = manajemen.updateStatusPaket(resi, "Terkirim", kurirId, lokasi, deskripsi);
        if (!success) {
            throw new NotFoundException("Paket tidak ditemukan: " + resi);
        }
        Paket paket = manajemen.cariPaketByResi(resi);
        sendResponse(exchange, 200, paketToResponse(paket));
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
        return response;
    }
}