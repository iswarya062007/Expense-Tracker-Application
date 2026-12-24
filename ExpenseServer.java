import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.*;

public class ExpenseServer {

    static final Path USERS = Path.of("users.csv");       // username,salt,hash
    static final Path EXPENSES = Path.of("expenses.csv"); // id,username,date,category,amount,note
    static final Map<String, String> sessions = new HashMap<>(); // token -> username
    static final SecureRandom random = new SecureRandom();

    public static void main(String[] args) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 8080), 0);
        server.createContext("/", ExpenseServer::handle);
        server.start();
        System.out.println("Open: http://localhost:8080");
    }

    static void handle(HttpExchange ex) throws IOException {
        try {
            String path = ex.getRequestURI().getPath();
            switch (path) {
                case "/", "/login.html" -> file(ex, "login.html", "text/html");
                case "/dashboard.html" -> file(ex, "dashboard.html", "text/html");
                case "/style.css" -> file(ex, "style.css", "text/css");
                case "/login.js" -> file(ex, "login.js", "text/javascript");
                case "/dashboard.js" -> file(ex, "dashboard.js", "text/javascript");
                default -> api(ex, path);
            }
        } catch (Exception e) {
            e.printStackTrace();
            send(ex, 500, "text/plain", "Server error");
        } finally {
            ex.close();
        }
    }

    static void api(HttpExchange ex, String path) throws Exception {
        boolean post = ex.getRequestMethod().equals("POST");
        Map<String, String> form = post ? form(ex) : Map.of();

        if (post && path.equals("/api/register")) {
            register(ex, form);
        } else if (post && path.equals("/api/login")) {
            login(ex, form);
        } else {
            String token = token(ex);
            String user = sessions.get(token);
            if (user == null) {
                send(ex, 401, "text/plain", "Please login");
            } else if (!post && path.equals("/api/expenses")) {
                list(ex, user);
            } else if (post && path.equals("/api/add")) {
                add(ex, user, form);
            } else if (post && path.equals("/api/delete")) {
                delete(ex, user, form.get("id"));
            } else if (post && path.equals("/api/logout")) {
                sessions.remove(token);
                send(ex, 200, "text/plain", "OK");
            } else {
                send(ex, 404, "text/plain", "Not found");
            }
        }
    }

    static synchronized void register(HttpExchange ex, Map<String, String> form) throws Exception {
        String name = form.getOrDefault("username", "").trim();
        String password = form.getOrDefault("password", "");
        if (!name.matches("[A-Za-z0-9_]{3,20}") || password.length() < 6) {
            send(ex, 400, "text/plain", "Username: 3-20 letters/numbers. Password: min 6");
            return;
        }
        if (findUser(name) != null) {
            send(ex, 400, "text/plain", "Username already irukku");
            return;
        }
        byte[] salt = new byte[16];
        random.nextBytes(salt);
        append(USERS, name + "," + Base64.getEncoder().encodeToString(salt) + "," + hash(password, salt));
        send(ex, 200, "text/plain", "Registered! Ippo login pannu");
    }

    static void login(HttpExchange ex, Map<String, String> form) throws Exception {
        String[] user = findUser(form.getOrDefault("username", "").trim());
        if (user == null || !MessageDigest.isEqual(
                user[2].getBytes(),
                hash(form.getOrDefault("password", ""), Base64.getDecoder().decode(user[1])).getBytes())) {
            send(ex, 401, "text/plain", "Wrong username or password");
            return;
        }
        String token = UUID.randomUUID().toString();
        sessions.put(token, user[0]);
        ex.getResponseHeaders().add("Set-Cookie", "session=" + token + "; HttpOnly; SameSite=Strict; Path=/");
        send(ex, 200, "text/plain", "OK");
    }

    static String[] findUser(String name) throws IOException {
        for (String line : read(USERS)) {
            String[] p = line.split(",");
            if (p[0].equalsIgnoreCase(name)) return p;
        }
        return null;
    }

    static String hash(String password, byte[] salt) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 210_000, 256);
        byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        return Base64.getEncoder().encodeToString(key);
    }

    // One line per expense: id\tdate\tcategory\tamount\tnote (values are URL encoded)
    static void list(HttpExchange ex, String user) throws IOException {
        StringBuilder out = new StringBuilder();
        for (String line : read(EXPENSES)) {
            String[] p = line.split(",", -1);
            if (p[1].equals(user)) {
                out.append(String.join("\t", p[0], p[2], p[3], p[4], p[5])).append('\n');
            }
        }
        send(ex, 200, "text/plain", out.toString());
    }

    static synchronized void add(HttpExchange ex, String user, Map<String, String> form) throws IOException {
        String category = form.getOrDefault("category", "").trim();
        double amount;
        try {
            amount = Double.parseDouble(form.getOrDefault("amount", ""));
        } catch (NumberFormatException e) {
            amount = -1;
        }
        if (category.isEmpty() || !(amount > 0) || Double.isInfinite(amount)) {
            send(ex, 400, "text/plain", "Category and valid amount venum");
            return;
        }
        append(EXPENSES, String.join(",", UUID.randomUUID().toString(), user, LocalDate.now().toString(),
                encode(category), String.valueOf(amount), encode(form.getOrDefault("note", "").trim())));
        send(ex, 200, "text/plain", "OK");
    }

    static synchronized void delete(HttpExchange ex, String user, String id) throws IOException {
        List<String> lines = new ArrayList<>(read(EXPENSES));
        lines.removeIf(line -> {
            String[] p = line.split(",", -1);
            return p[0].equals(id) && p[1].equals(user);
        });
        Files.write(EXPENSES, lines);
        send(ex, 200, "text/plain", "OK");
    }

    static List<String> read(Path path) throws IOException {
        return Files.exists(path) ? Files.readAllLines(path) : List.of();
    }

    static void append(Path path, String line) throws IOException {
        Files.writeString(path, line + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    static Map<String, String> form(HttpExchange ex) throws IOException {
        String body = new String(ex.getRequestBody().readNBytes(10_000), StandardCharsets.UTF_8);
        Map<String, String> map = new HashMap<>();
        for (String pair : body.split("&")) {
            String[] p = pair.split("=", 2);
            if (p.length == 2) map.put(p[0], URLDecoder.decode(p[1], StandardCharsets.UTF_8));
        }
        return map;
    }

    static String token(HttpExchange ex) {
        String cookies = ex.getRequestHeaders().getFirst("Cookie");
        if (cookies != null) {
            for (String c : cookies.split(";")) {
                if (c.trim().startsWith("session=")) return c.trim().substring(8);
            }
        }
        return "";
    }

    static void file(HttpExchange ex, String name, String type) throws IOException {
        send(ex, 200, type, Files.readString(Path.of("web", name)));
    }

    static void send(HttpExchange ex, int status, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) ex.getResponseBody().write(bytes);
    }
}
