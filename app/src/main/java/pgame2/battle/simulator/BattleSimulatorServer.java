package pgame2.battle.simulator;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.Desktop;
import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import pgame2.battle.BattlePrediction;

/** ループバックだけで待ち受ける調整ツール。通常ゲームからは起動しない。 */
public final class BattleSimulatorServer implements AutoCloseable {
    /** このプロセス専用のHTTPサーバー。 */
    private final HttpServer server;
    /** 起動時に固定する画面データ。 */
    private final byte[] html;

    /** 空いているポートで起動し、他のアプリと競合しないようにする。 */
    public BattleSimulatorServer(Path htmlPath) throws IOException {
        html = Files.readAllBytes(htmlPath);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    public URI uri() { return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/"); }

    /** 同一オリジンの画面からの要求だけを受け付け、入力エラーを画面へ返す。 */
    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String origin = exchange.getRequestHeaders().getFirst("Origin");
            if (!uri().getAuthority().equals(exchange.getRequestHeaders().getFirst("Host"))
                    || (origin != null && !origin.equals(uri().toString().replaceAll("/$", "")))) {
                respond(exchange, 403, Map.of("error", "この画面からのみ利用できます。")); return;
            }
            String path = exchange.getRequestURI().getPath();
            if (exchange.getRequestMethod().equals("GET") && path.equals("/")) {
                exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
                exchange.sendResponseHeaders(200, html.length); exchange.getResponseBody().write(html); return;
            }
            if (exchange.getRequestMethod().equals("GET") && path.equals("/api/metadata")) {
                respond(exchange, 200, BattleSimulator.metadata()); return;
            }
            if (!exchange.getRequestMethod().equals("POST")) { respond(exchange, 404, Map.of("error", "見つかりません。")); return; }
            byte[] bytes = exchange.getRequestBody().readNBytes(50_001);
            if (bytes.length > 50_000) { respond(exchange, 413, Map.of("error", "入力が大きすぎます。")); return; }
            try {
                var data = new HashMap<String, String>();
                for (String field : new String(bytes, StandardCharsets.UTF_8).split("&")) {
                    String[] pair = field.split("=", 2);
                    if (pair.length != 2) throw new IllegalArgumentException("入力形式が不正です。");
                    data.put(URLDecoder.decode(pair[0], StandardCharsets.UTF_8), URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
                }
                Object result;
                switch (path) {
                    case "/api/preview" -> result = BattleSimulator.preview(data);
                    case "/api/simulate" -> result = BattleSimulator.simulate(data);
                    case "/api/expression" -> {
                        double ratio = Double.parseDouble(data.getOrDefault("ratio", "NaN"));
                        if (!Double.isFinite(ratio) || ratio < 0 || ratio > 1) throw new IllegalArgumentException("消費率が不正です。");
                        result = Map.of("expression", BattlePrediction.expressionFor(ratio).toString());
                    }
                    default -> { respond(exchange, 404, Map.of("error", "見つかりません。")); return; }
                }
                respond(exchange, 200, result);
            } catch (IllegalArgumentException ex) {
                respond(exchange, 400, Map.of("error", ex.getMessage() == null ? "入力を確認してください。" : ex.getMessage()));
            } catch (RuntimeException ex) {
                ex.printStackTrace();
                respond(exchange, 500, Map.of("error", "計算に失敗しました。起動ウィンドウのログを確認してください。"));
            }
        }
    }

    /** JSON形式で応答し、古い計算結果のキャッシュを防ぐ。 */
    private static void respond(HttpExchange exchange, int status, Object value) throws IOException {
        byte[] bytes = json(value).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    /** 出力専用のJSONエンコード。入力は標準のURLエンコードを使うため依存ライブラリ不要。 */
    static String json(Object value) {
        if (value instanceof Map<?, ?> map)
            return "{" + String.join(",", map.entrySet().stream().map(e -> json(e.getKey().toString()) + ":" + json(e.getValue())).toList()) + "}";
        if (value instanceof Collection<?> list) return "[" + String.join(",", list.stream().map(BattleSimulatorServer::json).toList()) + "]";
        if (value instanceof Number || value instanceof Boolean) return value.toString();
        if (value == null) return "null";
        var text = new StringBuilder("\"");
        for (char ch : value.toString().toCharArray()) {
            if (ch == '"' || ch == '\\') text.append('\\').append(ch);
            else if (ch < 32) text.append(String.format("\\u%04x", (int) ch));
            else text.append(ch);
        }
        return text.append('"').toString();
    }

    @Override public void close() { server.stop(0); }

    /** 専用タスクから起動し、終了時にポートを解放する。 */
    public static void main(String[] args) throws IOException {
        var app = new BattleSimulatorServer(Path.of(args[0]));
        Runtime.getRuntime().addShutdownHook(new Thread(app::close));
        System.out.println("Battle simulator: " + app.uri());
        System.out.println("Press Ctrl+C in this window to stop the simulator.");
        if (args.length < 2 && Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            try { Desktop.getDesktop().browse(app.uri()); }
            catch (IOException ex) { System.err.println("ブラウザーを開けませんでした。上記URLを開いてください: " + ex.getMessage()); }
        }
    }
}
