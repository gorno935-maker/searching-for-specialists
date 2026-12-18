import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;

public class Main {
    record Service(int id, String title, String category, String city, int price, String master) {}
    static class Order { int id; int serviceId; String description, address, status = "CREATED"; }

    static final List<Service> services = new ArrayList<>(List.of(
        new Service(1, "Установка розеток", "Электрика", "Астана", 5000, "Иван"),
        new Service(2, "Замена смесителя", "Сантехника", "Астана", 8000, "Сергей"),
        new Service(3, "Генеральная уборка", "Клининг", "Алматы", 15000, "Айгуль"),
        new Service(4, "Сборка мебели", "Ремонт", "Астана", 10000, "Данияр")));
    static final List<Order> orders = new ArrayList<>();
    static int orderSeq = 1;

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);

        server.createContext("/", ex -> send(ex, 200, "text/plain; charset=utf-8",
            "Backend is running. Open index.html with VS Code Live Server."));

        // Каталог с фильтрами: /api/services?category=&city=&maxPrice=
        server.createContext("/api/services", ex -> {
            if (handleCors(ex)) return;
            Map<String, String> q = parse(ex.getRequestURI().getRawQuery());
            String cat = normalizeSearch(q.getOrDefault("category", ""));
            String city = normalizeSearch(q.getOrDefault("city", ""));
            int max = q.getOrDefault("maxPrice", "").isBlank() ? Integer.MAX_VALUE : Integer.parseInt(q.get("maxPrice").trim());
            StringJoiner sj = new StringJoiner(",", "[", "]");
            for (Service s : services) {
                if ((normalizeSearch(s.category()).contains(cat) || normalizeSearch(s.title()).contains(cat))
                    && normalizeSearch(s.city()).contains(city) && s.price() <= max)
                    sj.add(json(s));
            }
            send(ex, 200, "application/json; charset=utf-8", sj.toString());
        });

        // Список заказов (GET) и создание (POST: serviceId, description, address)
        server.createContext("/api/orders", ex -> {
            if (handleCors(ex)) return;
            if (ex.getRequestMethod().equals("POST")) {
                Map<String, String> f = parse(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                Order o = new Order();
                o.id = orderSeq++;
                o.serviceId = Integer.parseInt(f.getOrDefault("serviceId", "0"));
                o.description = f.getOrDefault("description", "");
                o.address = f.getOrDefault("address", "");
                orders.add(o);
                send(ex, 200, "application/json; charset=utf-8", json(o));
            } else {
                StringJoiner sj = new StringJoiner(",", "[", "]");
                for (Order o : orders) sj.add(json(o));
                send(ex, 200, "application/json; charset=utf-8", sj.toString());
            }
        });

        // Смена статуса (POST: id, status)
        server.createContext("/api/orders/status", ex -> {
            if (handleCors(ex)) return;
            Map<String, String> f = parse(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            int id = Integer.parseInt(f.getOrDefault("id", "0"));
            for (Order o : orders) if (o.id == id) o.status = f.getOrDefault("status", o.status);
            send(ex, 200, "application/json; charset=utf-8", "{\"ok\":true}");
        });

        server.start();
        System.out.println("Open in browser: http://localhost:8080");
    }

    static String json(Service s) {
        return "{\"id\":" + s.id() + ",\"title\":\"" + esc(s.title()) + "\",\"category\":\"" + esc(s.category())
            + "\",\"city\":\"" + esc(s.city()) + "\",\"price\":" + s.price() + ",\"master\":\"" + esc(s.master()) + "\"}";
    }

    static String json(Order o) {
        String title = services.stream().filter(s -> s.id() == o.serviceId).map(Service::title).findFirst().orElse("-");
        return "{\"id\":" + o.id + ",\"service\":\"" + esc(title) + "\",\"description\":\"" + esc(o.description)
            + "\",\"address\":\"" + esc(o.address) + "\",\"status\":\"" + o.status + "\"}";
    }

    static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", "");
    }

    static String normalizeSearch(String value) {
        return Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFKC)
            .trim()
            .replaceAll("\\s+", " ")
            .toLowerCase(Locale.ROOT)
            .replace('ё', 'е');
    }

    static Map<String, String> parse(String q) {
        Map<String, String> m = new HashMap<>();
        if (q == null || q.isEmpty()) return m;
        for (String p : q.split("&")) {
            String[] kv = p.split("=", 2);
            m.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
                  kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "");
        }
        return m;
    }

    static void send(HttpExchange ex, int code, String type, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type);
        ex.sendResponseHeaders(code, b.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(b); }
    }

    static boolean handleCors(HttpExchange ex) throws IOException {
        String origin = ex.getRequestHeaders().getFirst("Origin");
        if (origin != null && origin.matches("http://(localhost|127\\.0\\.0\\.1)(:\\d+)?")) {
            ex.getResponseHeaders().set("Access-Control-Allow-Origin", origin);
            ex.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
            ex.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
            ex.getResponseHeaders().set("Vary", "Origin");
        }
        if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) {
            ex.sendResponseHeaders(204, -1);
            ex.close();
            return true;
        }
        return false;
    }
}