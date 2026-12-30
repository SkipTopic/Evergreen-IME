package com.skiptopic.evergreen;

import java.io.ByteArrayOutputStream;
import java.net.Socket;
import java.util.HashMap;
import java.util.Map;

import org.json.JSONObject;

/**
 * Network layer for voice input: DeepSeek speech recognition
 * (POST /v1/tools/asr, multipart field "file") and API Key check
 * (GET /models), both over the pure-Java TLS connection in
 * HttpClient / PinnedTlsClient. No Android classes are used here.
 */
class VoiceApi {
    static final String HOST = "api.deepseek.com";
    static final int PORT = 443;

    private VoiceApi() {}

    static class Call {
        volatile HttpClient.Response resp;
        volatile Socket sock;
        volatile boolean aborted;

        void abort() {
            aborted = true;
            HttpClient.Response r = resp;
            if (r != null) r.close();
            Socket s = sock;
            if (s != null) {
                try { s.close(); } catch (Throwable ignore) {}
            }
        }
    }

    static class Result {
        String text = "";
        String error;
        boolean stopped;
        int code;
    }

    /** Returns null when the key works, otherwise a message for the user. */
    static String verifyKey(String apiKey) {
        if (apiKey == null) apiKey = "";
        apiKey = apiKey.trim();
        if (apiKey.length() == 0) return "请先填写 API Key";
        Map<String, String> h = new HashMap<String, String>();
        h.put("Authorization", "Bearer " + apiKey);
        h.put("Accept", "application/json");
        HttpClient.Response resp = null;
        try {
            resp = HttpClient.request(HOST, PORT, false, "GET", "/models", h, null, 15000, 20000);
            String body = resp.readBodyText(4096);
            if (resp.code == 200) return null;
            if (resp.code == 401) return "API Key 无效（401）";
            if (resp.code == 404 || resp.code == 405) {
                return "服务端未提供模型列表接口（HTTP " + resp.code + "）";
            }
            return "HTTP " + resp.code + errorFromBody(body);
        } catch (Throwable t) {
            return friendlyError(t);
        } finally {
            if (resp != null) resp.close();
        }
    }

    /**
     * Speech recognition: POST /v1/tools/asr (multipart file field, WAV mono
     * 16-bit PCM, <= 120 s / 8 MiB), returns JSON {text}. DeepSeek only.
     */
    static Result transcribe(String apiKey, byte[] wav) {
        return transcribe(apiKey, wav, null);
    }

    static Result transcribe(String apiKey, byte[] wav, Call call) {
        Result result = new Result();
        if (apiKey == null) apiKey = "";
        apiKey = apiKey.trim();
        if (apiKey.length() == 0) {
            result.error = "请先在设置里填写 DeepSeek API Key";
            return result;
        }
        HttpClient.Response resp = null;
        try {
            String boundary = "----EvergreenBoundary" + Long.toString(System.currentTimeMillis(), 36);
            ByteArrayOutputStream bos = new ByteArrayOutputStream(wav.length + 512);
            String head = "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"file\"; filename=\"recording.wav\"\r\n"
                    + "Content-Type: audio/wav\r\n\r\n";
            bos.write(head.getBytes("UTF-8"));
            bos.write(wav);
            bos.write(("\r\n--" + boundary + "--\r\n").getBytes("UTF-8"));
            byte[] body = bos.toByteArray();

            Map<String, String> h = new HashMap<String, String>();
            h.put("Authorization", "Bearer " + apiKey);
            h.put("Content-Type", "multipart/form-data; boundary=" + boundary);
            h.put("Accept", "application/json");

            resp = HttpClient.request(HOST, PORT, false, "POST", "/v1/tools/asr", h, body,
                    15000, 300000, call);
            if (call != null) {
                call.resp = resp;
                call.sock = null;
            }
            if (call != null && call.aborted) {
                result.stopped = true;
                return result;
            }
            result.code = resp.code;
            String rb = resp.readBodyText(131072);
            if (resp.code != 200) {
                result.error = httpError(resp.code, rb);
                return result;
            }
            try {
                JSONObject o = new JSONObject(rb);
                result.text = o.optString("text", "").trim();
            } catch (Throwable pe) {
                result.error = "语音识别返回格式不对";
            }
            return result;
        } catch (Throwable t) {
            if (call != null && call.aborted) result.stopped = true;
            else result.error = friendlyError(t);
            return result;
        } finally {
            if (resp != null) resp.close();
        }
    }

    static String httpError(int code, String body) {
        String extra = errorFromBody(body);
        if (code == 401) return "API Key 无效或已失效（401）" + extra;
        if (code == 402) return "账户余额不足（402）" + extra;
        if (code == 408) return "上传超时（408）" + extra;
        if (code == 413) return "录音文件太大（413）" + extra;
        if (code == 429) return "请求太频繁或额度受限（429）" + extra;
        if (code == 400) return "请求参数有误（400）" + extra;
        if (code == 500 || code == 502 || code == 503 || code == 504) {
            return "服务器暂时不可用（" + code + "）" + extra;
        }
        return "请求失败（HTTP " + code + "）" + extra;
    }

    private static String optStringValue(JSONObject o, String key) {
        if (o == null) return "";
        Object v = o.opt(key);
        return v instanceof String ? (String) v : "";
    }

    /** Extracts a user-readable error message from a JSON error body. */
    static String errorFromBody(String body) {
        if (body == null) return "";
        String msg = null;
        try {
            JSONObject o = new JSONObject(body);
            Object err = o.opt("error");
            if (err instanceof JSONObject) {
                JSONObject e = (JSONObject) err;
                msg = optStringValue(e, "message");
                if (msg.length() == 0) msg = optStringValue(e, "msg");
                if (msg.length() == 0) msg = optStringValue(e, "detail");
                if (msg.length() == 0) msg = optStringValue(e, "code");
            } else if (err instanceof String) {
                msg = (String) err;
            }
            if (msg == null || msg.length() == 0) {
                String m2 = optStringValue(o, "message");
                if (m2.length() == 0) m2 = optStringValue(o, "msg");
                if (m2.length() == 0) m2 = optStringValue(o, "error_msg");
                if (m2.length() == 0) m2 = optStringValue(o, "error_description");
                if (m2.length() > 0) msg = m2;
            }
        } catch (Throwable ignore) {
            msg = null;
        }
        if (msg == null) return "";
        msg = msg.trim();
        if (msg.length() == 0) return "";
        if (msg.length() > 200) msg = msg.substring(0, 200) + "…";
        return "：" + msg;
    }

    static String friendlyError(Throwable t) {
        String m = t.getMessage();
        if (m == null) m = "";
        if (t instanceof java.net.UnknownHostException) return "无法解析域名，请检查网络";
        if (t instanceof java.net.SocketTimeoutException) return "网络超时，请检查网络后重试";
        if (t instanceof java.net.ConnectException) return "连接不上服务器，请检查网络";
        if (m.indexOf("证书校验失败") >= 0) return m + "（请检查手机日期是否正确）";
        return "网络错误：" + t.getClass().getSimpleName() + (m.length() > 0 ? " " + m : "");
    }
}
