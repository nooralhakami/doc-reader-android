package com.nooralhakami.docreader;

import java.io.*;
import java.nio.charset.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/** Pure-Java document parsers (no Android deps, unit-testable on JVM). */
public class Parsers {
    static final int MAX_ENTRY = 32 * 1024 * 1024;

    public static String extOf(String name) {
        if (name == null) return "";
        int q = name.indexOf('?'); if (q > 0) name = name.substring(0, q);
        int d = name.lastIndexOf('.');
        return d < 0 ? "" : name.substring(d + 1).toLowerCase(Locale.ROOT);
    }

    public static String decodeText(byte[] b) {
        if (b.length >= 3 && (b[0]&0xFF)==0xEF && (b[1]&0xFF)==0xBB && (b[2]&0xFF)==0xBF)
            return new String(b, 3, b.length-3, StandardCharsets.UTF_8);
        if (b.length >= 2 && (b[0]&0xFF)==0xFF && (b[1]&0xFF)==0xFE)
            return new String(b, 2, b.length-2, StandardCharsets.UTF_16LE);
        if (b.length >= 2 && (b[0]&0xFF)==0xFE && (b[1]&0xFF)==0xFF)
            return new String(b, 2, b.length-2, StandardCharsets.UTF_16BE);
        // Heuristic UTF-16LE without BOM (many zero high bytes)
        int zeros = 0, n = Math.min(b.length, 2000);
        for (int i = 1; i < n; i += 2) if (b[i] == 0) zeros++;
        if (n > 20 && zeros > n / 4) return new String(b, StandardCharsets.UTF_16LE);
        try {
            return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(b)).toString();
        } catch (CharacterCodingException e) {
            try { return new String(b, "windows-1256"); }
            catch (UnsupportedEncodingException e2) { return new String(b, StandardCharsets.ISO_8859_1); }
        }
    }

    static Map<String, byte[]> unzip(byte[] data, String... wantedPrefixes) throws IOException {
        Map<String, byte[]> out = new LinkedHashMap<>();
        ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(data));
        ZipEntry e; byte[] buf = new byte[8192];
        while ((e = zis.getNextEntry()) != null) {
            String name = e.getName();
            boolean want = wantedPrefixes.length == 0;
            for (String p : wantedPrefixes) if (name.startsWith(p) || name.equals(p)) want = true;
            if (!want || e.isDirectory()) continue;
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            int r; long total = 0;
            while ((r = zis.read(buf)) > 0) {
                total += r; if (total > MAX_ENTRY) break;
                bos.write(buf, 0, r);
            }
            out.put(name, bos.toByteArray());
        }
        zis.close();
        return out;
    }

    static String xmlText(byte[] xml, String... textTags) {
        // Generic: collect text of given local tag names, paragraph tags -> newline handled by caller regex
        String s = decodeText(xml);
        return s;
    }

    static String unescapeXml(String s) {
        return s.replace("&lt;","<").replace("&gt;",">").replace("&quot;","\"")
                .replace("&apos;","'").replace("&#39;","'").replace("&nbsp;"," ")
                .replaceAll("&#(\\d+);", " ").replace("&amp;","&");
    }

    /** Extract runs: for DOCX/PPTX/ODT style XML. paraTag ends paragraph, textTag holds text. */
    static String extractRuns(String xml, String paraLocal, String[] textLocals, String tabLocal, String breakLocal) {
        StringBuilder out = new StringBuilder();
        // Tokenize tags and text
        Matcher m = Pattern.compile("<([^>]+)>|([^<]+)").matcher(xml);
        boolean inText = false;
        while (m.find()) {
            if (m.group(2) != null) {
                if (inText) out.append(unescapeXml(m.group(2)));
                continue;
            }
            String tag = m.group(1).trim();
            boolean closing = tag.startsWith("/");
            if (closing) tag = tag.substring(1);
            boolean selfClose = tag.endsWith("/");
            if (selfClose) tag = tag.substring(0, tag.length()-1).trim();
            String name = tag.split("\\s")[0];
            String local = name.contains(":") ? name.substring(name.indexOf(':')+1) : name;
            if (!closing) {
                for (String t : textLocals) if (local.equals(t)) inText = true;
                if (tabLocal != null && local.equals(tabLocal)) out.append('\t');
                if (breakLocal != null && local.equals(breakLocal)) out.append('\n');
                if (local.equals("tab")) out.append('\t');
                if (local.equals("s") && name.startsWith("text:")) out.append(' ');
            } else {
                for (String t : textLocals) if (local.equals(t)) inText = false;
                if (paraLocal != null && local.equals(paraLocal)) out.append('\n');
                if (local.equals("tc") || local.equals("table-cell")) out.append('\t');
                if (local.equals("tr") || local.equals("table-row")) out.append('\n');
            }
        }
        return out.toString().replaceAll("[ \\t]+\\n", "\n").replaceAll("\\n{3,}", "\n\n").trim();
    }

    public static String parseDocx(byte[] data) throws IOException {
        Map<String, byte[]> z = unzip(data, "word/document.xml");
        byte[] doc = z.get("word/document.xml");
        if (doc == null) throw new IOException("ليس ملف DOCX صالحًا");
        return extractRuns(decodeText(doc), "p", new String[]{"t"}, "tab", "br");
    }

    public static String parsePptx(byte[] data) throws IOException {
        Map<String, byte[]> z = unzip(data, "ppt/slides/slide");
        List<String> keys = new ArrayList<>();
        for (String k : z.keySet()) if (k.matches("ppt/slides/slide\\d+\\.xml")) keys.add(k);
        Collections.sort(keys, (a,b) -> Integer.compare(slideNum(a), slideNum(b)));
        if (keys.isEmpty()) throw new IOException("ليس ملف PPTX صالحًا");
        StringBuilder out = new StringBuilder();
        int i = 1;
        for (String k : keys) {
            out.append("— شريحة ").append(i++).append(" —\n");
            out.append(extractRuns(decodeText(z.get(k)), "p", new String[]{"t"}, null, "br")).append("\n\n");
        }
        return out.toString().trim();
    }
    static int slideNum(String k) {
        Matcher m = Pattern.compile("(\\d+)").matcher(k);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    public static String parseXlsx(byte[] data) throws IOException {
        Map<String, byte[]> z = unzip(data, "xl/");
        List<String> shared = new ArrayList<>();
        byte[] ss = z.get("xl/sharedStrings.xml");
        if (ss != null) {
            String x = decodeText(ss);
            Matcher m = Pattern.compile("<si>(.*?)</si>", Pattern.DOTALL).matcher(x);
            while (m.find()) shared.add(extractRuns(m.group(1), null, new String[]{"t"}, null, null));
        }
        // Sheet names in order
        List<String> names = new ArrayList<>();
        byte[] wb = z.get("xl/workbook.xml");
        if (wb != null) {
            Matcher m = Pattern.compile("<sheet[^>]*name=\"([^\"]*)\"").matcher(decodeText(wb));
            while (m.find()) names.add(unescapeXml(m.group(1)));
        }
        List<String> sheetKeys = new ArrayList<>();
        for (String k : z.keySet()) if (k.matches("xl/worksheets/sheet\\d+\\.xml")) sheetKeys.add(k);
        Collections.sort(sheetKeys, (a,b) -> Integer.compare(slideNum(a), slideNum(b)));
        if (sheetKeys.isEmpty()) throw new IOException("ليس ملف XLSX صالحًا");
        StringBuilder out = new StringBuilder();
        int idx = 0;
        for (String k : sheetKeys) {
            String title = idx < names.size() ? names.get(idx) : ("ورقة " + (idx+1));
            idx++;
            out.append("— ").append(title).append(" —\n");
            String x = decodeText(z.get(k));
            Matcher rows = Pattern.compile("<row[^>]*>(.*?)</row>", Pattern.DOTALL).matcher(x);
            List<List<String>> table = new ArrayList<>();
            while (rows.find()) {
                List<String> cells = new ArrayList<>();
                Matcher cm = Pattern.compile("<c(?:\\s+([^>]*))?>(.*?)</c>|<c(?:\\s+([^>]*))?/>", Pattern.DOTALL).matcher(rows.group(1));
                while (cm.find()) {
                    String attrs = cm.group(1) != null ? cm.group(1) : cm.group(3);
                    String inner = cm.group(2) == null ? "" : cm.group(2);
                    String type = attr(attrs, "t");
                    String val = "";
                    Matcher vm = Pattern.compile("<v>(.*?)</v>", Pattern.DOTALL).matcher(inner);
                    Matcher im = Pattern.compile("<t[^>]*>(.*?)</t>", Pattern.DOTALL).matcher(inner);
                    if ("s".equals(type) && vm.find()) {
                        try { int si = Integer.parseInt(vm.group(1).trim());
                              if (si >= 0 && si < shared.size()) val = shared.get(si); } catch (Exception ignored) {}
                    } else if (("inlineStr".equals(type) || "str".equals(type)) && im.find()) {
                        val = unescapeXml(im.group(1));
                    } else if (vm.find()) {
                        val = unescapeXml(vm.group(1).trim());
                    }
                    cells.add(val.replace("\n", " "));
                }
                table.add(cells);
            }
            out.append(formatTable(table)).append("\n\n");
        }
        return out.toString().trim();
    }
    static String attr(String attrs, String name) {
        if (attrs == null) return null;
        Matcher m = Pattern.compile(name + "=\"([^\"]*)\"").matcher(attrs);
        return m.find() ? m.group(1) : null;
    }

    public static String formatTable(List<List<String>> table) {
        int cols = 0;
        for (List<String> r : table) cols = Math.max(cols, r.size());
        int[] w = new int[cols];
        for (List<String> r : table)
            for (int i = 0; i < r.size(); i++) w[i] = Math.min(40, Math.max(w[i], r.get(i).length()));
        StringBuilder out = new StringBuilder();
        for (List<String> r : table) {
            for (int i = 0; i < cols; i++) {
                String c = i < r.size() ? r.get(i) : "";
                if (c.length() > 40) c = c.substring(0, 39) + "…";
                out.append(c);
                for (int p = c.length(); p < w[i]; p++) out.append(' ');
                out.append(" │ ");
            }
            out.append('\n');
        }
        return out.toString();
    }

    public static String parseOdf(byte[] data) throws IOException {
        Map<String, byte[]> z = unzip(data, "content.xml");
        byte[] c = z.get("content.xml");
        if (c == null) throw new IOException("ليس ملف OpenDocument صالحًا");
        String xml = decodeText(c);
        // ODF text nodes are direct text inside text:p / text:h / text:span
        StringBuilder out = new StringBuilder();
        Matcher m = Pattern.compile("<([^>]+)>|([^<]+)").matcher(xml);
        boolean inBody = xml.contains("office:body");
        boolean body = !inBody;
        while (m.find()) {
            if (m.group(2) != null) {
                if (body) out.append(unescapeXml(m.group(2)));
                continue;
            }
            String tag = m.group(1).trim();
            boolean closing = tag.startsWith("/");
            if (closing) tag = tag.substring(1);
            boolean selfClose = tag.endsWith("/");
            if (selfClose) tag = tag.substring(0, tag.length()-1).trim();
            String name = tag.split("\\s")[0];
            if (name.equals("office:body")) body = !closing;
            if (!body) continue;
            if (!closing && name.equals("text:tab")) out.append('\t');
            if (!closing && name.equals("text:s")) out.append(' ');
            if (!closing && name.equals("text:line-break")) out.append('\n');
            if (closing && (name.equals("text:p") || name.equals("text:h") || name.equals("table:table-row")))
                out.append('\n');
            if (closing && name.equals("table:table-cell")) out.append('\t');
            if (!closing && name.equals("draw:page")) out.append("\n— صفحة —\n");
        }
        return out.toString().replaceAll("[ \\t]+\\n", "\n").replaceAll("\\n{3,}", "\n\n").trim();
    }

    public static String parseEpub(byte[] data) throws IOException {
        Map<String, byte[]> all = unzip(data);
        byte[] container = all.get("META-INF/container.xml");
        String opfPath = null;
        if (container != null) {
            Matcher m = Pattern.compile("full-path=\"([^\"]+)\"").matcher(decodeText(container));
            if (m.find()) opfPath = m.group(1);
        }
        List<String> spine = new ArrayList<>();
        Map<String, String> manifest = new HashMap<>();
        String base = "";
        if (opfPath != null && all.containsKey(opfPath)) {
            int slash = opfPath.lastIndexOf('/');
            base = slash >= 0 ? opfPath.substring(0, slash + 1) : "";
            String opf = decodeText(all.get(opfPath));
            Matcher im = Pattern.compile("<item\\s+([^>]*)/?>").matcher(opf);
            while (im.find()) {
                String id = attr(im.group(1), "id"), href = attr(im.group(1), "href");
                if (id != null && href != null) manifest.put(id, href);
            }
            Matcher sm = Pattern.compile("<itemref\\s+([^>]*)/?>").matcher(opf);
            while (sm.find()) {
                String idref = attr(sm.group(1), "idref");
                if (idref != null && manifest.containsKey(idref)) spine.add(manifest.get(idref));
            }
        }
        if (spine.isEmpty()) {
            for (String k : all.keySet())
                if (k.endsWith(".xhtml") || k.endsWith(".html") || k.endsWith(".htm")) spine.add(k);
            Collections.sort(spine);
            base = "";
        }
        StringBuilder out = new StringBuilder();
        for (String href : spine) {
            String path = href.startsWith(base) || base.isEmpty() ? href : base + href;
            byte[] page = all.get(path);
            if (page == null) page = all.get(href);
            if (page == null) continue;
            String text = htmlToText(decodeText(page));
            if (!text.isEmpty()) out.append(text).append("\n\n");
        }
        if (out.length() == 0) throw new IOException("تعذر قراءة محتوى الكتاب");
        return out.toString().trim();
    }

    public static String htmlToText(String html) {
        String s = html.replaceAll("(?is)<script.*?</script>", " ")
                       .replaceAll("(?is)<style.*?</style>", " ")
                       .replaceAll("(?i)<br\\s*/?>", "\n")
                       .replaceAll("(?i)</(p|div|h[1-6]|li|tr|blockquote)>", "\n")
                       .replaceAll("(?i)<li[^>]*>", "• ")
                       .replaceAll("(?i)</t[dh]>", "\t")
                       .replaceAll("<[^>]+>", "");
        s = unescapeXml(s);
        return s.replaceAll("[ \\t]+", " ").replaceAll(" ?\n ?", "\n")
                .replaceAll("\\n{3,}", "\n\n").trim();
    }

    public static String parseRtf(String rtf) {
        StringBuilder out = new StringBuilder();
        int depth = 0, skipDepth = -1;
        Set<String> skipGroups = new HashSet<>(Arrays.asList(
            "fonttbl","colortbl","stylesheet","info","pict","object","header","footer","footnote","themedata","colorschememapping","latentstyles","datastore"));
        int i = 0, n = rtf.length();
        while (i < n) {
            char c = rtf.charAt(i);
            if (c == '{') { depth++; i++; continue; }
            if (c == '}') { if (skipDepth == depth) skipDepth = -1; depth--; i++; continue; }
            if (c == '\\') {
                int j = i + 1;
                if (j < n && rtf.charAt(j) == '\'') {
                    if (skipDepth < 0 && j + 2 < n) {
                        try {
                            int v = Integer.parseInt(rtf.substring(j+1, j+3), 16);
                            out.append(new String(new byte[]{(byte) v}, "windows-1256"));
                        } catch (Exception ignored) {}
                    }
                    i = j + 3; continue;
                }
                StringBuilder word = new StringBuilder();
                while (j < n && Character.isLetter(rtf.charAt(j))) word.append(rtf.charAt(j++));
                StringBuilder num = new StringBuilder();
                if (j < n && rtf.charAt(j) == '-') num.append(rtf.charAt(j++));
                while (j < n && Character.isDigit(rtf.charAt(j))) num.append(rtf.charAt(j++));
                if (j < n && rtf.charAt(j) == ' ') j++;
                String w = word.toString();
                if (skipGroups.contains(w) && skipDepth < 0) skipDepth = depth;
                if (skipDepth < 0) {
                    switch (w) {
                        case "par": case "line": out.append('\n'); break;
                        case "tab": out.append('\t'); break;
                        case "cell": out.append('\t'); break;
                        case "row": out.append('\n'); break;
                        case "u":
                            try { int v = Integer.parseInt(num.toString());
                                  if (v < 0) v += 65536; out.append((char) v); } catch (Exception ignored) {}
                            // skip fallback char
                            if (j < n && rtf.charAt(j) != '\\' && rtf.charAt(j) != '{' && rtf.charAt(j) != '}') j++;
                            break;
                        default: break;
                    }
                }
                i = Math.max(j, i + 1); continue;
            }
            if (skipDepth < 0 && c != '\r' && c != '\n') out.append(c);
            i++;
        }
        return out.toString().replaceAll("[ \\t]+\\n", "\n").replaceAll("\\n{3,}", "\n\n").trim();
    }

    public static List<List<String>> parseCsv(String text, char delim) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean inQ = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inQ) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i+1) == '"') { cell.append('"'); i++; }
                    else inQ = false;
                } else cell.append(c);
            } else if (c == '"') inQ = true;
            else if (c == delim) { row.add(cell.toString()); cell.setLength(0); }
            else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i+1) == '\n') i++;
                row.add(cell.toString()); cell.setLength(0);
                rows.add(row); row = new ArrayList<>();
            } else cell.append(c);
        }
        if (cell.length() > 0 || !row.isEmpty()) { row.add(cell.toString()); rows.add(row); }
        return rows;
    }

    public static String prettyJson(String s) {
        StringBuilder out = new StringBuilder();
        int indent = 0; boolean inStr = false, esc = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inStr) {
                out.append(c);
                if (esc) esc = false;
                else if (c == '\\') esc = true;
                else if (c == '"') inStr = false;
                continue;
            }
            switch (c) {
                case '"': inStr = true; out.append(c); break;
                case '{': case '[':
                    out.append(c).append('\n'); indent++;
                    for (int k = 0; k < indent; k++) out.append("  ");
                    break;
                case '}': case ']':
                    out.append('\n'); indent = Math.max(0, indent - 1);
                    for (int k = 0; k < indent; k++) out.append("  ");
                    out.append(c); break;
                case ',': out.append(c).append('\n');
                    for (int k = 0; k < indent; k++) out.append("  ");
                    break;
                case ':': out.append(": "); break;
                default: if (!Character.isWhitespace(c)) out.append(c);
            }
        }
        return out.toString();
    }

    public static String prettyXml(String s) {
        String t = s.replaceAll(">\\s*<", ">\n<");
        StringBuilder out = new StringBuilder();
        int indent = 0;
        for (String line : t.split("\n")) {
            String l = line.trim();
            if (l.isEmpty()) continue;
            if (l.startsWith("</")) indent = Math.max(0, indent - 1);
            for (int k = 0; k < indent; k++) out.append("  ");
            out.append(l).append('\n');
            if (l.startsWith("<") && !l.startsWith("</") && !l.endsWith("/>")
                && !l.startsWith("<?") && !l.startsWith("<!") && !l.contains("</")) indent++;
        }
        return out.toString().trim();
    }

    /** Legacy OLE (.doc/.xls/.ppt): best-effort readable-string extraction. */
    public static String extractLegacyText(byte[] data) {
        List<String> runs = new ArrayList<>();
        // UTF-16LE runs (Arabic + Latin)
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i + 1 < data.length; i += 2) {
            int lo = data[i] & 0xFF, hi = data[i+1] & 0xFF;
            int cp = lo | (hi << 8);
            if (isReadable(cp)) cur.append((char) cp);
            else { if (cur.length() >= 4) runs.add(cur.toString()); cur.setLength(0); }
        }
        if (cur.length() >= 4) runs.add(cur.toString());
        if (runs.size() < 3) {
            cur.setLength(0);
            for (byte bb : data) {
                int v = bb & 0xFF;
                if ((v >= 32 && v < 127) || v >= 0xC0) cur.append((char) v);
                else { if (cur.length() >= 5) runs.add(cur.toString()); cur.setLength(0); }
            }
            if (cur.length() >= 5) runs.add(cur.toString());
        }
        // Dedupe consecutive, drop junk-heavy runs
        StringBuilder out = new StringBuilder();
        String prev = "";
        for (String r : runs) {
            String t = r.trim();
            if (t.length() < 4 || t.equals(prev)) continue;
            int letters = 0;
            for (char ch : t.toCharArray()) if (Character.isLetter(ch)) letters++;
            if (letters < t.length() / 2) continue;
            out.append(t).append('\n');
            prev = t;
            if (out.length() > 500000) break;
        }
        return out.toString().trim();
    }
    static boolean isReadable(int cp) {
        return cp == 9 || cp == 10 || cp == 13
            || (cp >= 32 && cp < 127)
            || (cp >= 0x0600 && cp <= 0x06FF)   // Arabic
            || (cp >= 0x0750 && cp <= 0x077F)
            || (cp >= 0xFB50 && cp <= 0xFDFF)
            || (cp >= 0xFE70 && cp <= 0xFEFF)
            || (cp >= 0x00C0 && cp <= 0x024F);
    }

    public static boolean isZip(byte[] d) {
        return d.length > 4 && d[0] == 'P' && d[1] == 'K';
    }
    public static boolean isPdf(byte[] d) {
        return d.length > 5 && d[0]=='%' && d[1]=='P' && d[2]=='D' && d[3]=='F';
    }
    public static boolean isImage(byte[] d) {
        if (d.length < 12) return false;
        if ((d[0]&0xFF)==0xFF && (d[1]&0xFF)==0xD8) return true;               // JPEG
        if ((d[0]&0xFF)==0x89 && d[1]=='P' && d[2]=='N' && d[3]=='G') return true; // PNG
        if (d[0]=='G' && d[1]=='I' && d[2]=='F') return true;                    // GIF
        if (d[0]=='R' && d[1]=='I' && d[2]=='F' && d[3]=='F'
            && d[8]=='W' && d[9]=='E' && d[10]=='B' && d[11]=='P') return true;  // WEBP
        if (d[0]=='B' && d[1]=='M') return true;                                 // BMP
        return false;
    }

    // ---------- Markdown / conversion helpers (v2.1) ----------
    public static boolean isCodeExt(String e) {
        return e.matches("py|js|ts|jsx|tsx|java|kt|kts|swift|rs|go|php|rb|sql|css|scss|sh|bash|zsh|c|h|cpp|cs|yaml|yml|toml|ini|env|diff|gitignore|gradle|properties");
    }
    public static List<String[]> markdownHeadings(String md) {
        List<String[]> out = new ArrayList<>();
        boolean code = false;
        for (String line : md.split("\n", -1)) {
            if (line.trim().startsWith("```")) { code = !code; continue; }
            if (code) continue;
            Matcher m = Pattern.compile("^(#{1,6})\\s+(.+?)\\s*#*\\s*$").matcher(line);
            if (m.matches()) out.add(new String[]{String.valueOf(m.group(1).length()),
                m.group(2).replaceAll("[*`_]", "").trim()});
        }
        return out;
    }
    static String mdCell(String c) { return c.replace("|", "\\|").replace("\n", " ").trim(); }
    public static String tableToMarkdown(List<List<String>> table) {
        if (table.isEmpty()) return "";
        int cols = 0; for (List<String> r : table) cols = Math.max(cols, r.size());
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < table.size(); i++) {
            out.append("|");
            for (int c = 0; c < cols; c++)
                out.append(" ").append(mdCell(c < table.get(i).size() ? table.get(i).get(c) : "")).append(" |");
            out.append("\n");
            if (i == 0) { out.append("|"); for (int c = 0; c < cols; c++) out.append(" --- |"); out.append("\n"); }
        }
        return out.toString();
    }
    public static String htmlToMarkdown(String html) {
        String s = html.replaceAll("(?is)<script.*?</script>", " ")
            .replaceAll("(?is)<style.*?</style>", " ");
        Matcher hm = Pattern.compile("(?is)<h([1-6])[^>]*>(.*?)</h\\1>").matcher(s);
        StringBuffer sb = new StringBuffer();
        while (hm.find()) {
            int n = Integer.parseInt(hm.group(1));
            String hashes = "######".substring(0, n);
            hm.appendReplacement(sb, Matcher.quoteReplacement(
                "\n" + hashes + " " + htmlToText(hm.group(2)) + "\n"));
        }
        hm.appendTail(sb); s = sb.toString();
        Matcher am = Pattern.compile("(?is)<a[^>]*href=\"([^\"]*)\"[^>]*>(.*?)</a>").matcher(s);
        sb = new StringBuffer();
        while (am.find()) am.appendReplacement(sb, Matcher.quoteReplacement(
            "[" + htmlToText(am.group(2)) + "](" + am.group(1) + ")"));
        am.appendTail(sb); s = sb.toString();
        s = s.replaceAll("(?is)<(strong|b)>(.*?)</\\1>", "**$2**")
             .replaceAll("(?is)<(em|i)>(.*?)</\\1>", "*$2*")
             .replaceAll("(?i)<li[^>]*>", "\n- ")
             .replaceAll("(?i)<br\\s*/?>", "\n")
             .replaceAll("(?i)</(p|div|tr|blockquote|ul|ol|table)>", "\n\n")
             .replaceAll("(?i)</t[dh]>", " | ")
             .replaceAll("<[^>]+>", "");
        return unescapeXml(s).replaceAll("[ \\t]+", " ").replaceAll("\\n{3,}", "\n\n").trim();
    }
    public static String textToMarkdown(String title, String text) {
        String t = title == null ? "وثيقة" : title.replaceAll("\\.[^.]+$", "");
        return "# " + t + "\n\n" + text.trim() + "\n";
    }
    public static String markdownToHtml(String title, String md) {
        StringBuilder b = new StringBuilder();
        boolean code = false, list = false;
        for (String line : md.split("\n", -1)) {
            String l = line.trim();
            if (l.startsWith("```")) { b.append(code ? "</code></pre>\n" : "<pre><code>"); code = !code; continue; }
            if (code) { b.append(escapeHtml(line)).append("\n"); continue; }
            Matcher h = Pattern.compile("^(#{1,6})\\s+(.*)$").matcher(l);
            if (h.matches()) {
                if (list) { b.append("</ul>\n"); list = false; }
                int n = h.group(1).length();
                b.append("<h").append(n).append(">").append(inlineHtml(h.group(2)))
                 .append("</h").append(n).append(">\n"); continue;
            }
            if (l.matches("[-*+]\\s+.*")) {
                if (!list) { b.append("<ul>\n"); list = true; }
                b.append("<li>").append(inlineHtml(l.replaceFirst("^[-*+]\\s+", ""))).append("</li>\n"); continue;
            }
            if (list) { b.append("</ul>\n"); list = false; }
            if (l.isEmpty()) continue;
            if (l.startsWith("|")) { b.append("<p>").append(escapeHtml(l)).append("</p>\n"); continue; }
            b.append("<p>").append(inlineHtml(l)).append("</p>\n");
        }
        if (list) b.append("</ul>\n");
        if (code) b.append("</code></pre>\n");
        return "<!DOCTYPE html><html lang=\"ar\" dir=\"rtl\"><head><meta charset=\"utf-8\">"
            + "<title>" + escapeHtml(title == null ? "" : title) + "</title>"
            + "<style>body{font-family:sans-serif;line-height:1.8;max-width:800px;margin:auto;padding:24px}"
            + "pre{direction:ltr;text-align:left;overflow-x:auto;background:#f4f4f4;padding:12px}</style></head><body>"
            + b + "</body></html>";
    }
    static String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
    static String inlineHtml(String s) {
        String e = escapeHtml(s);
        e = e.replaceAll("\\*\\*(.+?)\\*\\*", "<strong>$1</strong>");
        e = e.replaceAll("`([^`]+)`", "<code>$1</code>");
        e = e.replaceAll("\\[([^\\]]+)\\]\\(([^)]+)\\)", "<a href=\"$2\">$1</a>");
        return e;
    }
    public static String jsonTree(String s) {
        String pretty = prettyJson(s);
        StringBuilder out = new StringBuilder();
        for (String line : pretty.split("\n")) {
            String t = line.trim();
            int indent = (line.length() - line.replaceFirst("^ +", "").length()) / 2;
            for (int i = 0; i < indent; i++) out.append("│  ");
            if (t.endsWith("{") || t.endsWith("[")) out.append("▸ ");
            else if (t.startsWith("}") || t.startsWith("]")) out.append("▾ ");
            else out.append("· ");
            out.append(t).append("\n");
        }
        return out.toString();
    }
}
