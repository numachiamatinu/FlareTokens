package dev.tmdevelopment.flaretokens.web;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;

public final class TMDWeb {
   public static final String API = "https://tmstudio.dev/e/v1/";
   public static final String EDITOR = "https://editor.tmstudio.dev/";
   public static final int DEFAULT_MINUTES = 120;
   public static final int MAX_MINUTES = 1440;
   private static final int MAX_BODY = 16777216; // the changes can carry the pictures of the drawn menus
   private static final SecureRandom RANDOM = new SecureRandom();
   private final String plugin;
   private final String page;
   private final String userAgent;
   private final String api;
   private final String editor;
   private final Map<String, TMDWeb.Session> sessions = new ConcurrentHashMap<>();

   public TMDWeb(String plugin, String page, String version) {
      this(plugin, page, version, System.getProperty("flare.web.api", "https://tmstudio.dev/e/v1/"), "https://editor.tmstudio.dev/");
   }

   public TMDWeb(String plugin, String page, String version, String api, String editor) {
      this.plugin = plugin;
      this.page = page;
      this.userAgent = plugin + "/" + version;
      this.api = api;
      this.editor = editor;
   }

   public String plugin() {
      return this.plugin;
   }

   public TMDWeb.Session session(String owner) {
      TMDWeb.Session s = this.sessions.get(key(owner));
      if (s != null && !s.alive()) {
         this.sessions.remove(key(owner));
         return null;
      } else {
         return s;
      }
   }

   public void forget(String owner) {
      this.sessions.remove(key(owner));
   }

   public TMDWeb.Session open(String owner, Map<String, Object> bundle, int minutes) throws IOException {
      int m = Math.max(5, Math.min(1440, minutes));
      TMDWeb.Session old = this.sessions.remove(key(owner));
      if (old != null) {
         this.closeQuietly(old);
      }

      String key = newKey();
      Map<String, Object> b = new LinkedHashMap<>();
      b.putAll(bundle);
      b.put("plugin", this.plugin);
      b.put("format", 1);
      b.put("minutes", m);
      Map<String, Object> body = new LinkedHashMap<>();
      body.put("key", key);
      body.put("bundle", b);
      byte[] out = TMDWeb.Json.write(body).getBytes(StandardCharsets.UTF_8);
      if (out.length > 2097152) {
         throw new TMDWeb.WebException(413, "Too large");
      } else {
         Object answer = this.request("POST", this.api + "session", out, null);
         Object id = answer instanceof Map ? ((Map)answer).get("id") : null;
         if (id instanceof String && ((String)id).matches("[A-Za-z0-9]{6,64}")) {
            TMDWeb.Session s = new TMDWeb.Session((String)id, key, System.currentTimeMillis(), m, this.editor + this.page + "/" + id + "#" + key);
            this.sessions.put(key(owner), s);
            return s;
         } else {
            throw new TMDWeb.WebException(0, "Bad answer");
         }
      }
   }

   public Map<String, Object> changes(String owner, String code) throws IOException {
      TMDWeb.Session s = this.session(owner);
      if (s == null) {
         throw new TMDWeb.WebException(-1, "No session");
      } else {
         String c = code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
         if (!c.matches("[A-HJ-NP-Z2-9]{6}")) {
            throw new TMDWeb.WebException(404, "Bad code");
         } else {
            Object answer = this.request("GET", this.api + "changes/" + c, null, s.key);
            Object ch = answer instanceof Map ? ((Map)answer).get("changes") : null;
            if (!(ch instanceof Map)) {
               throw new TMDWeb.WebException(0, "Bad answer");
            } else {
               return (Map<String, Object>)ch;
            }
         }
      }
   }

   public boolean close(String owner) {
      TMDWeb.Session s = this.sessions.remove(key(owner));
      if (s == null) {
         return false;
      } else {
         this.closeQuietly(s);
         return true;
      }
   }

   public void closeAll() {
      for (String k : new ArrayList<>(this.sessions.keySet())) {
         TMDWeb.Session s = this.sessions.remove(k);
         if (s != null && s.alive()) {
            this.closeQuietly(s);
         }
      }
   }

   private void closeQuietly(TMDWeb.Session s) {
      try {
         this.request("DELETE", this.api + "session/" + s.id, null, s.key, 2000);
      } catch (IOException var3) {
      }
   }

   private Object request(String method, String url, byte[] body, String xKey) throws IOException {
      return this.request(method, url, body, xKey, 15000);
   }

   private Object request(String method, String url, byte[] body, String xKey, int timeout) throws IOException {
      if (!url.startsWith("https://") && !url.startsWith("http://127.0.0.1:")) {
         throw new TMDWeb.WebException(0, "Only https");
      } else {
         HttpURLConnection c;
         try {
            c = (HttpURLConnection)new URL(url).openConnection();
         } catch (IOException var26) {
            throw new TMDWeb.WebException(0, var26.getMessage());
         }

         Object e;
         try {
            c.setRequestMethod(method);
            c.setConnectTimeout(Math.min(8000, timeout));
            c.setReadTimeout(timeout);
            c.setUseCaches(false);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", this.userAgent);
            c.setRequestProperty("Accept", "application/json");
            if (xKey != null) {
               c.setRequestProperty("X-Key", xKey);
            }

            if (body != null) {
               c.setDoOutput(true);
               c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
               c.setFixedLengthStreamingMode(body.length);
               OutputStream o = c.getOutputStream();

               try {
                  o.write(body);
               } finally {
                  o.close();
               }
            }

            int status = c.getResponseCode();
            InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = in == null ? "" : read(in);
            if (status != 200) {
               throw new TMDWeb.WebException(status, "HTTP " + status);
            }

            try {
               e = TMDWeb.Json.read(text);
            } catch (IllegalArgumentException var24) {
               throw new TMDWeb.WebException(0, "Bad answer");
            }
         } catch (TMDWeb.WebException var27) {
            throw var27;
         } catch (IOException var28) {
            throw new TMDWeb.WebException(0, var28.getMessage() == null ? var28.getClass().getSimpleName() : var28.getMessage());
         } finally {
            c.disconnect();
         }

         return e;
      }
   }

   private static String read(InputStream in) throws IOException {
      String var4;
      try {
         ByteArrayOutputStream b = new ByteArrayOutputStream();
         byte[] buf = new byte[8192];

         int n;
         while ((n = in.read(buf)) > 0) {
            b.write(buf, 0, n);
            if (b.size() > 8388608) {
               throw new IOException("Answer too large");
            }
         }

         var4 = new String(b.toByteArray(), StandardCharsets.UTF_8);
      } finally {
         in.close();
      }

      return var4;
   }

   private static String newKey() {
      byte[] b = new byte[16];
      RANDOM.nextBytes(b);
      StringBuilder s = new StringBuilder(32);

      for (byte x : b) {
         s.append(String.format("%02x", x & 255));
      }

      return s.toString();
   }

   private static String key(String owner) {
      return owner == null ? "console" : owner.toLowerCase(Locale.ROOT);
   }

   public static final class Json {
      private final String s;
      private int i;

      private Json(String s) {
         this.s = s;
      }

      public static Object read(String text) {
         TMDWeb.Json j = new TMDWeb.Json(text == null ? "" : text);
         j.ws();
         Object v = j.value(0);
         j.ws();
         if (j.i != j.s.length()) {
            throw new IllegalArgumentException("Extra text at " + j.i);
         } else {
            return v;
         }
      }

      public static String write(Object v) {
         StringBuilder b = new StringBuilder();
         write(b, v);
         return b.toString();
      }

      private static void write(StringBuilder b, Object v) {
         if (v == null) {
            b.append("null");
         } else if (v instanceof String) {
            quote(b, (String)v);
         } else if (v instanceof Boolean || v instanceof Integer || v instanceof Long) {
            b.append(v);
         } else if (v instanceof Number) {
            double d = ((Number)v).doubleValue();
            b.append(!Double.isNaN(d) && !Double.isInfinite(d) ? String.valueOf(v) : "0");
         } else if (v instanceof Map) {
            b.append('{');
            boolean first = true;

            for (Entry<?, ?> e : ((Map<?, ?>)v).entrySet()) {
               if (!first) {
                  b.append(',');
               }

               first = false;
               quote(b, String.valueOf(e.getKey()));
               b.append(':');
               write(b, e.getValue());
            }

            b.append('}');
         } else if (v instanceof Iterable) {
            b.append('[');
            boolean first = true;
            Iterator<?> it = ((Iterable)v).iterator();

            while (it.hasNext()) {
               if (!first) {
                  b.append(',');
               }

               first = false;
               write(b, it.next());
            }

            b.append(']');
         } else {
            quote(b, String.valueOf(v));
         }
      }

      private static void quote(StringBuilder b, String t) {
         b.append('"');

         for (int k = 0; k < t.length(); k++) {
            char c = t.charAt(k);
            switch (c) {
               case '\t':
                  b.append("\\t");
                  break;
               case '\n':
                  b.append("\\n");
                  break;
               case '\r':
                  b.append("\\r");
                  break;
               case '"':
                  b.append("\\\"");
                  break;
               case '\\':
                  b.append("\\\\");
                  break;
               default:
                  if (c >= ' ' && c != 8232 && c != 8233) {
                     b.append(c);
                  } else {
                     b.append(String.format("\\u%04x", Integer.valueOf(c)));
                  }
            }
         }

         b.append('"');
      }

      private void ws() {
         while (this.i < this.s.length() && Character.isWhitespace(this.s.charAt(this.i))) {
            this.i++;
         }
      }

      private Object value(int depth) {
         if (depth > 64) {
            throw new IllegalArgumentException("Too deep");
         } else if (this.i >= this.s.length()) {
            throw new IllegalArgumentException("End of text");
         } else {
            char c = this.s.charAt(this.i);
            if (c == '{') {
               this.i++;
               Map<String, Object> m = new LinkedHashMap<>();
               this.ws();
               if (this.peek('}')) {
                  return m;
               } else {
                  while (true) {
                     this.ws();
                     if (this.i >= this.s.length() || this.s.charAt(this.i) != '"') {
                        throw new IllegalArgumentException("Name expected at " + this.i);
                     }

                     String k = this.string();
                     this.ws();
                     this.expect(':');
                     this.ws();
                     m.put(k, this.value(depth + 1));
                     this.ws();
                     if (this.peek('}')) {
                        return m;
                     }

                     this.expect(',');
                  }
               }
            } else if (c == '[') {
               this.i++;
               List<Object> l = new ArrayList<>();
               this.ws();
               if (this.peek(']')) {
                  return l;
               } else {
                  while (true) {
                     this.ws();
                     l.add(this.value(depth + 1));
                     this.ws();
                     if (this.peek(']')) {
                        return l;
                     }

                     this.expect(',');
                  }
               }
            } else if (c == '"') {
               return this.string();
            } else if (this.s.startsWith("true", this.i)) {
               this.i += 4;
               return Boolean.TRUE;
            } else if (this.s.startsWith("false", this.i)) {
               this.i += 5;
               return Boolean.FALSE;
            } else if (this.s.startsWith("null", this.i)) {
               this.i += 4;
               return null;
            } else {
               int start = this.i;

               while (this.i < this.s.length() && "+-0123456789.eE".indexOf(this.s.charAt(this.i)) >= 0) {
                  this.i++;
               }

               if (start == this.i) {
                  throw new IllegalArgumentException("Value expected at " + this.i);
               } else {
                  String n = this.s.substring(start, this.i);

                  try {
                     return n.matches("-?\\d{1,18}") ? Long.parseLong(n) : Double.parseDouble(n);
                  } catch (NumberFormatException var6) {
                     throw new IllegalArgumentException("Bad number at " + start);
                  }
               }
            }
         }
      }

      private boolean peek(char c) {
         if (this.i < this.s.length() && this.s.charAt(this.i) == c) {
            this.i++;
            return true;
         } else {
            return false;
         }
      }

      private void expect(char c) {
         if (!this.peek(c)) {
            throw new IllegalArgumentException("'" + c + "' expected at " + this.i);
         }
      }

      private String string() {
         this.i++;
         StringBuilder b = new StringBuilder();

         while (this.i < this.s.length()) {
            char c = this.s.charAt(this.i++);
            if (c == '"') {
               return b.toString();
            }

            if (c != '\\') {
               b.append(c);
            } else {
               if (this.i >= this.s.length()) {
                  break;
               }

               char e = this.s.charAt(this.i++);
               switch (e) {
                  case 'b':
                     b.append('\b');
                     break;
                  case 'c':
                  case 'd':
                  case 'e':
                  case 'g':
                  case 'h':
                  case 'i':
                  case 'j':
                  case 'k':
                  case 'l':
                  case 'm':
                  case 'o':
                  case 'p':
                  case 'q':
                  case 's':
                  default:
                     b.append(e);
                     break;
                  case 'f':
                     b.append('\f');
                     break;
                  case 'n':
                     b.append('\n');
                     break;
                  case 'r':
                     b.append('\r');
                     break;
                  case 't':
                     b.append('\t');
                     break;
                  case 'u':
                     if (this.i + 4 > this.s.length()) {
                        throw new IllegalArgumentException("Bad escape");
                     }

                     try {
                        b.append((char)Integer.parseInt(this.s.substring(this.i, this.i + 4), 16));
                     } catch (NumberFormatException var5) {
                        throw new IllegalArgumentException("Bad escape");
                     }

                     this.i += 4;
               }
            }
         }

         throw new IllegalArgumentException("Unclosed text");
      }
   }

   public static final class Session {
      public final String id;
      public final String key;
      public final long created;
      public final int minutes;
      public final String link;

      Session(String id, String key, long created, int minutes, String link) {
         this.id = id;
         this.key = key;
         this.created = created;
         this.minutes = minutes;
         this.link = link;
      }

      public boolean alive() {
         return System.currentTimeMillis() - this.created < this.minutes * 60000L;
      }

      public long minutesLeft() {
         return Math.max(0L, (this.created + this.minutes * 60000L - System.currentTimeMillis()) / 60000L);
      }
   }

   public static final class WebException extends IOException {
      public final int status;

      public WebException(int status, String message) {
         super(message);
         this.status = status;
      }
   }
}
