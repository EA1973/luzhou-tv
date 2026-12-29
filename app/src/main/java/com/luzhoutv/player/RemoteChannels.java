package com.luzhoutv.player;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * 远程频道列表：启动时从网上拉一次 channels.json，成功就用它覆盖内置频道，
 * 失败（离线、源站换域名、JSON 写错、地址打不开）一律静默回落内置列表，绝不影响播放。
 *
 * 支持两种写法（任选其一）：
 * <pre>
 * {"channels": [{"name": "新闻综合频道", "url": "https://...", "tag": "LZTV-1", "desc": "说明"}]}
 * [{"name": "新闻综合频道", "url": "https://..."}]
 * </pre>
 *
 * 这样换源、加频道只改仓库里的 channels.json，不必重新打包 APK。
 */
public final class RemoteChannels {

    private static final String TAG = "RemoteChannels";
    private static final String UA = "Mozilla/5.0 (Linux; Android 12; Tablet) LZTV/1.0.3";

    /** 依次尝试，谁先返回合法内容就用谁（jsDelivr 做国内加速，raw 直连兜底） */
    private static final String[] SOURCES = {
            "https://cdn.jsdelivr.net/gh/EA1973/luzhou-tv@main/channels.json",
            "https://raw.githubusercontent.com/EA1973/luzhou-tv/main/channels.json"
    };

    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 6000;
    private static final int MAX_BYTES = 64 * 1024;
    private static final int MAX_CHANNELS = 12;

    private RemoteChannels() {
    }

    /** 阻塞方法，必须在子线程调用；拉不到或内容不合法时返回 null */
    public static Channel[] fetch() {
        for (String source : SOURCES) {
            String body = httpGet(source);
            if (body == null) {
                continue;
            }
            Channel[] list = parse(body);
            if (list != null) {
                Log.i(TAG, "远程频道生效：" + list.length + " 个，来源 " + source);
                return list;
            }
            Log.w(TAG, "内容不合法，跳过：" + source);
        }
        Log.i(TAG, "远程频道不可用，继续用内置列表");
        return null;
    }

    // ---------------------------------------------------------------- 网络

    private static String httpGet(String urlStr) {
        HttpURLConnection conn = null;
        InputStream in = null;
        try {
            // 加时间戳避开 CDN 缓存，改完 channels.json 下次启动就能看到
            String full = urlStr + (urlStr.contains("?") ? "&" : "?") + "t=" + System.currentTimeMillis();
            conn = (HttpURLConnection) new URL(full).openConnection();
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("Cache-Control", "no-cache");
            if (conn.getResponseCode() != 200) {
                Log.w(TAG, "HTTP " + conn.getResponseCode() + " @ " + urlStr);
                return null;
            }
            in = conn.getInputStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] tmp = new byte[4096];
            int n;
            while ((n = in.read(tmp)) > 0) {
                buf.write(tmp, 0, n);
                if (buf.size() > MAX_BYTES) {
                    Log.w(TAG, "内容超过 " + MAX_BYTES + " 字节，放弃");
                    return null;
                }
            }
            String body = buf.toString("UTF-8");
            // 去掉可能存在的 BOM
            if (!body.isEmpty() && body.charAt(0) == '\uFEFF') {
                body = body.substring(1);
            }
            return body;
        } catch (Throwable t) {
            Log.w(TAG, "请求失败：" + t.getClass().getSimpleName() + " " + t.getMessage());
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignored) {
                }
            }
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    // ---------------------------------------------------------------- 解析

    private static Channel[] parse(String body) {
        try {
            String text = body.trim();
            if (text.isEmpty()) {
                return null;
            }
            JSONArray arr;
            if (text.startsWith("[")) {
                arr = new JSONArray(text);
            } else {
                JSONObject root = new JSONObject(text);
                arr = root.optJSONArray("channels");
                if (arr == null) {
                    arr = root.optJSONArray("list");
                }
            }
            if (arr == null || arr.length() == 0) {
                return null;
            }

            List<Channel> list = new ArrayList<>();
            List<String> urls = new ArrayList<>();
            for (int i = 0; i < arr.length() && list.size() < MAX_CHANNELS; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                String name = cut(o.optString("name", "").trim(), 24);
                String url = o.optString("url", "").trim();
                if (name.isEmpty() || !(url.startsWith("http://") || url.startsWith("https://"))) {
                    continue;
                }
                if (urls.contains(url)) {
                    continue;   // 去重
                }
                String tag = cut(o.optString("tag", "").trim(), 12);
                String desc = cut(o.optString("desc", "").trim(), 40);
                urls.add(url);
                list.add(new Channel(name, url,
                        tag.isEmpty() ? "自定义" : tag,
                        desc.isEmpty() ? "来自远程频道配置" : desc));
            }
            return list.isEmpty() ? null : list.toArray(new Channel[0]);
        } catch (Throwable t) {
            Log.w(TAG, "JSON 解析失败：" + t.getMessage());
            return null;
        }
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
