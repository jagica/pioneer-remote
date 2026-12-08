package com.jagica.pioneerremote;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Internet radio: station search on radio-browser.info, playback on the
 * receiver's DLNA renderer (AVTransport). All methods block: call off the UI thread.
 */
final class Radio {

    static final class Station {
        final String name, url, country;
        final int bitrate;

        Station(String name, String url, String country, int bitrate) {
            this.name = name;
            this.url = url;
            this.country = country;
            this.bitrate = bitrate;
        }

        JSONObject toJson() throws JSONException {
            return new JSONObject().put("name", name).put("url", url)
                    .put("country", country).put("bitrate", bitrate);
        }

        static Station fromJson(JSONObject o) {
            return new Station(o.optString("name"), o.optString("url"),
                    o.optString("country"), o.optInt("bitrate"));
        }

        String subtitle() {
            String s = country == null ? "" : country;
            if (bitrate > 0) s += (s.isEmpty() ? "" : "  ·  ") + bitrate + " kbps";
            return s;
        }
    }

    private static final String AVT = "urn:schemas-upnp-org:service:AVTransport:1";
    private static final String[] API = {
            "https://all.api.radio-browser.info", "https://de1.api.radio-browser.info",
            "https://de2.api.radio-browser.info", "https://fi1.api.radio-browser.info",
            "https://nl1.api.radio-browser.info", "https://at1.api.radio-browser.info"};

    private String controlUrl;
    private String goodHost;
    private String controlIp;

    // ------------------------------------------------------------ search

    /** Search stations. Keeps MP3 streams over plain http (what the receiver plays). */
    List<Station> search(Map<String, String> query) throws IOException {
        StringBuilder q = new StringBuilder("codec=MP3&hidebroken=true&order=votes&reverse=true&limit=120");
        for (Map.Entry<String, String> e : query.entrySet()) {
            q.append('&').append(e.getKey()).append('=')
                    .append(URLEncoder.encode(e.getValue(), "UTF-8"));
        }
        // start with the server that worked last time
        List<String> hosts = new ArrayList<>();
        if (goodHost != null) hosts.add(goodHost);
        for (String h : API) if (!h.equals(goodHost)) hosts.add(h);
        int dnsFail = 0;
        String lastMsg = "";
        for (String host : hosts) {
            try {
                String json = get(host + "/json/stations/search?" + q, 8000);
                goodHost = host;
                return parse(json);
            } catch (java.net.UnknownHostException e) {
                dnsFail++;
                lastMsg = "unknown host";
            } catch (IOException e) {
                lastMsg = e.getMessage();
            }
        }
        if (dnsFail == hosts.size()) {
            throw new IOException("the phone cannot look up any station server. "
                    + "Check that the phone has internet (try a web page).");
        }
        throw new IOException("no station server answered (" + lastMsg + ")");
    }

    private static List<Station> parse(String json) throws IOException {
        List<Station> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length() && out.size() < 50; i++) {
                JSONObject o = a.getJSONObject(i);
                String url = o.optString("url_resolved", "");
                if (!url.startsWith("http://")) continue;
                // the receiver needs a plain MP3 stream: skip unknown bitrate, HLS and playlists
                if (o.optInt("bitrate", 0) <= 0) continue;
                if (o.optInt("hls", 0) == 1) continue;
                String lower = url.toLowerCase(java.util.Locale.ROOT);
                int qm = lower.indexOf('?');
                String path = qm >= 0 ? lower.substring(0, qm) : lower;
                if (path.endsWith(".m3u") || path.endsWith(".m3u8") || path.endsWith(".pls")
                        || path.endsWith(".asx") || path.endsWith(".xspf")) continue;
                String name = o.optString("name", "").trim();
                if (name.isEmpty()) continue;
                out.add(new Station(name, url, o.optString("countrycode", ""), o.optInt("bitrate", 0)));
            }
        } catch (JSONException e) {
            throw new IOException("Bad answer from station server");
        }
        return out;
    }

    // ------------------------------------------------------------ DLNA

    /** Find the AVTransport control URL of the receiver. */
    private String control(String ip) throws IOException {
        if (controlUrl != null && ip.equals(controlIp)) return controlUrl;
        String[] candidates = {
                "http://" + ip + ":8080/description.xml",
                "http://" + ip + ":49152/description.xml",
                "http://" + ip + ":49153/description.xml",
                "http://" + ip + ":49154/description.xml"};
        for (String desc : candidates) {
            try {
                String xml = get(desc, 4000);
                Matcher svc = Pattern.compile("<service>(.*?)</service>", Pattern.DOTALL).matcher(xml);
                while (svc.find()) {
                    String block = svc.group(1);
                    if (!block.contains(AVT)) continue;
                    Matcher c = Pattern.compile("<controlURL>\\s*(.*?)\\s*</controlURL>").matcher(block);
                    if (c.find()) {
                        controlUrl = new URL(new URL(desc), c.group(1)).toString();
                        controlIp = ip;
                        return controlUrl;
                    }
                }
            } catch (IOException ignored) {
                // try next
            }
        }
        throw new IOException("Network player not found. Is the receiver on?");
    }

    /** True when the receiver's network player answers. */
    boolean playerReady(String ip) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(ip, 8080), 1500);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    void play(String ip, Station st) throws IOException {
        String ctrl = control(ip);
        String meta = "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" "
                + "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" "
                + "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">"
                + "<item id=\"1\" parentID=\"0\" restricted=\"1\"><dc:title>" + esc(st.name) + "</dc:title>"
                + "<upnp:class>object.item.audioItem.audioBroadcast</upnp:class>"
                + "<res protocolInfo=\"http-get:*:audio/mpeg:*\">" + esc(st.url) + "</res></item></DIDL-Lite>";
        soap(ctrl, "SetAVTransportURI", "<InstanceID>0</InstanceID><CurrentURI>" + esc(st.url)
                + "</CurrentURI><CurrentURIMetaData>" + esc(meta) + "</CurrentURIMetaData>");
        soap(ctrl, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>");
    }

    void stop(String ip) throws IOException {
        soap(control(ip), "Stop", "<InstanceID>0</InstanceID>");
    }

    private static void soap(String url, String action, String args) throws IOException {
        String env = "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" "
                + "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>"
                + "<u:" + action + " xmlns:u=\"" + AVT + "\">" + args + "</u:" + action + ">"
                + "</s:Body></s:Envelope>";
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(10000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
        c.setRequestProperty("SOAPACTION", "\"" + AVT + "#" + action + "\"");
        try (OutputStream o = c.getOutputStream()) {
            o.write(env.getBytes(StandardCharsets.UTF_8));
        }
        int code = c.getResponseCode();
        c.disconnect();
        if (code != 200) throw new IOException(action + " refused (HTTP " + code + ")");
    }

    // ------------------------------------------------------------ helpers

    private static String get(String url, int timeout) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeout);
        c.setReadTimeout(timeout);
        c.setRequestProperty("User-Agent", "PioneerRemote/1.0 (personal app)");
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    static String esc(String t) {
        return t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
