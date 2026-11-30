package controller.tracking;

import com.sun.net.httpserver.HttpExchange;
import controller.BaseController;
import controller.Manajemen;
import dto.ErrorResponse;
import dto.TrackingResponse;
import model.Layanan.RiwayatPelacakan;
import model.Paket.Paket;
import util.HttpUtil;

import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;

public class TrackingController extends BaseController {

    private final Manajemen manajemen = Manajemen.getInstance();

    @Override
    protected void handleInternal(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();

        if (path.startsWith("/api/tracking/") && "GET".equals(method)) {
            getTracking(exchange);
        } else if ("OPTIONS".equals(method)) {
            handleOptions(exchange);
        } else {
            sendResponse(exchange, 404, new ErrorResponse("Endpoint tidak ditemukan", 404));
        }
    }

    public void getTracking(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String resi = path.substring(path.lastIndexOf('/') + 1);

        Paket paket = manajemen.cariPaketByResi(resi);
        if (paket == null) {
            sendResponse(exchange, 404, new ErrorResponse("Paket tidak ditemukan: " + resi, 404));
            return;
        }

        TrackingResponse response = new TrackingResponse();
        response.setNoResi(paket.getNoResi());
        response.setNamaPenerima(paket.getNamaPenerima());
        response.setStatusTerkini(paket.getStatusTerkini());
        response.setPosTerkini(paket.getPosTerkini());
        response.setEstimasiHari(paket.getEstimasiHari());

        List<RiwayatPelacakan> riwayatList = paket.getRiwayatPelacakan();
        if (riwayatList != null) {
            List<TrackingResponse.RiwayatItem> riwayatItems = riwayatList.stream().map(r -> {
                TrackingResponse.RiwayatItem item = new TrackingResponse.RiwayatItem();
                item.setWaktuUpdate(r.getWaktuUpdate() != null ? r.getWaktuUpdate().toString() : "");
                item.setLokasiUpdate(r.getLokasiUpdate());
                item.setDeskripsiStatus(r.getDeskripsiStatus());
                return item;
            }).collect(Collectors.toList());
            response.setRiwayat(riwayatItems);
        }

        sendResponse(exchange, 200, response);
    }
}