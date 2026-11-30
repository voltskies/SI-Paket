package controller.gudang;

import com.sun.net.httpserver.HttpExchange;
import controller.BaseController;
import controller.Manajemen;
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
import java.util.List;
import java.util.stream.Collectors;

public class GudangController extends BaseController {

    private final Manajemen manajemen = Manajemen.getInstance();

    @Override
    protected void handleInternal(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();

        if ("OPTIONS".equals(method)) {
            handleOptions(exchange);
            return;
        }
        if ("/api/gudang/paket".equals(path)) {
            if ("GET".equals(method)) {
                getAllPaket(exchange);
            } else if ("POST".equals(method)) {
                createPaket(exchange);
            } else {
                sendResponse(exchange, 405, new ErrorResponse("Method tidak diizinkan", 405));
            }
        } else if (path.startsWith("/api/gudang/paket/")) {
            handleDetail(exchange, path);
        } else {
            sendResponse(exchange, 404, new ErrorResponse("Endpoint tidak ditemukan", 404));
        }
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

    private void handleDetail(HttpExchange exchange, String path) throws IOException {
        String[] parts = path.split("/");
        if (parts.length < 5) {
            throw new ValidationException("Format path tidak valid");
        }
        String resi = parts[4];
        String action = parts.length > 5 ? parts[5] : "";
        String method = exchange.getRequestMethod();

        int userId = requireGudangAuth(exchange);

        if ("transit".equals(action) && "PATCH".equals(method)) {
            updateTransit(exchange, resi, userId);
        } else if ("assign-kurir".equals(action) && "PATCH".equals(method)) {
            assignKurir(exchange, resi);
        } else {
            sendResponse(exchange, 404, new ErrorResponse("Endpoint tidak ditemukan", 404));
        }
    }

    public void getAllPaket(HttpExchange exchange) throws IOException {
        requireGudangAuth(exchange);

        String query = exchange.getRequestURI().getQuery();
        String statusFilter = null;
        String jenisFilter = null;
        if (query != null) {
            for (String param : query.split("&")) {
                if (param.startsWith("status=")) statusFilter = param.substring(7);
                if (param.startsWith("jenis_paket=")) jenisFilter = param.substring(12);
            }
        }

        List<Paket> paketList = manajemen.findAllPaket(statusFilter, jenisFilter);
        List<PaketResponse> responses = paketList.stream().map(this::paketToResponse).collect(Collectors.toList());
        sendResponse(exchange, 200, responses);
    }

    public void createPaket(HttpExchange exchange) throws IOException {
        requireGudangAuth(exchange);

        dto.PaketRequest req = HttpUtil.readAndParseBody(exchange, dto.PaketRequest.class);

        if (req == null || req.getNamaPenerima() == null || req.getAlamatAsal() == null ||
            req.getAlamatTujuan() == null || req.getBeratKg() <= 0 || req.getIdPengguna() == null) {
            throw new ValidationException("Semua field wajib diisi: id_pengguna, nama_penerima, alamat_asal, alamat_tujuan, berat_kg");
        }

        String noResi = "RESI-" + System.currentTimeMillis();
        Paket paket;
        if ("Express".equalsIgnoreCase(req.getJenisPaket())) {
            paket = new PaketExpress();
        } else {
            paket = new PaketReguler();
        }

        paket.setIdPengguna(req.getIdPengguna());
        paket.setNoResi(noResi);
        paket.setNamaPengirim("Pengguna_" + req.getIdPengguna());
        paket.setNamaPenerima(req.getNamaPenerima());
        paket.setAlamatAsal(req.getAlamatAsal());
        paket.setAlamatTujuan(req.getAlamatTujuan());
        paket.setBeratKg(req.getBeratKg());
        paket.setJenisPaket(req.getJenisPaket());
        paket.setTarifDasar(paket.getTarifDasar());
        paket.setBiayaPrioritas(paket instanceof PaketExpress ? ((PaketExpress) paket).getBiayaPrioritas() : 0);

        if (req.getIdKurir() != null) {
            paket.setIdKurir(req.getIdKurir());
        }

        if (!manajemen.tambahPaket(paket)) {
            throw new exception.InternalException("Gagal membuat paket");
        }
        sendResponse(exchange, 201, paketToResponse(paket));
    }

    private void updateTransit(HttpExchange exchange, String resi, int userId) throws IOException {
        dto.PaketRequest req = HttpUtil.readAndParseBody(exchange, dto.PaketRequest.class);
        if (req == null || req.getStatusTerkini() == null || req.getPosTerkini() == null) {
            throw new ValidationException("Field status, lokasi_update, deskripsi_status wajib diisi");
        }

        boolean success = manajemen.updatePosTransit(resi, req.getPosTerkini(), userId);
        if (!success) {
            throw new NotFoundException("Paket tidak ditemukan: " + resi);
        }
        Paket paket = manajemen.cariPaketByResi(resi);
        sendResponse(exchange, 200, paketToResponse(paket));
    }

    private void assignKurir(HttpExchange exchange, String resi) throws IOException {
        dto.PaketRequest req = HttpUtil.readAndParseBody(exchange, dto.PaketRequest.class);
        if (req == null || req.getIdKurir() == null) {
            throw new ValidationException("Field id_kurir wajib diisi");
        }

        boolean success = manajemen.assignKurir(resi, req.getIdKurir());
        if (!success) {
            throw new NotFoundException("Paket tidak ditemukan atau kurir tidak valid: " + resi);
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