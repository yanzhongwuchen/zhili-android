package app.shiyu.journal;

import org.json.*;
import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;

/** Converts one provider response to suggestions. Records from the prompt remain read-only. */
final class ArrangementReply {
    record Attempt(Mind.Result result, boolean needsRepair, String textWithoutCards) {}
    private static final int LIMIT = 50;
    private static final String[] COMMON = {"tags","location","priority","startAt","endAt","planDate"};
    private static final String[] COURSE = {"clock","weekday","period","periodEnd","firstWeek","lastWeek","parity","teacher","advance"};

    static String visible(String raw) {
        String s = raw.trim();
        if (s.startsWith("\uFEFF")) s = s.substring(1).trim();
        while (s.startsWith("<think>")) {
            int end = s.indexOf("</think>");
            if (end < 0) return "";
            s = s.substring(end + 8).trim();
        }
        return s;
    }

    static Attempt decode(String raw, Map<Long,Ledger.Item> allowed, long turn) {
        String body = visible(raw);
        int start = 0;
        for (; start < body.length(); start++) {
            char token = body.charAt(start);
            if (token == '{') break;
            if (token == '[') {
                int next = start + 1;
                while (next < body.length() && Character.isWhitespace(body.charAt(next))) next++;
                if (next == body.length() || body.charAt(next) == '{' || body.charAt(next) == ']') break;
            }
        }
        if (start == body.length()) return fallback(body.contains("```") ? "" : body);
        Object root;
        try {
            JSONTokener tokens = new JSONTokener(body.substring(start));
            root = tokens.nextValue();
            // Multiple payloads are ambiguous. Never treat a quoted example as the actual batch.
            while (tokens.more()) {
                char c = tokens.next();
                if (c == '{' || c == '[') return fallback("");
            }
        } catch (JSONException e) { return fallback(""); }
        JSONObject envelope = root instanceof JSONObject obj ? obj : null;
        String reply = envelope != null && envelope.opt("reply") instanceof String s ? Mind.clip(s.trim(),12000) : "";
        JSONArray rows = envelope == null && root instanceof JSONArray a ? a : null;
        if (envelope != null) {
            rows = envelope.optJSONArray("items");
            if (rows == null && envelope.optJSONObject("items") != null)
                rows = new JSONArray().put(envelope.optJSONObject("items"));
            else if (!envelope.has("items") && envelope.has("title") && envelope.has("kind"))
                rows = new JSONArray().put(envelope);
        }
        if (rows == null) return fallback(reply);
        if (rows.length() == 0) return reply.isEmpty() ? fallback("") :
                new Attempt(new Mind.Result(reply,Collections.emptyList()),false,reply);

        List<Ledger.Item> cards = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        Set<Long> touched = new HashSet<>();
        int invalid = 0, unlinked = 0;
        for (int n = 0; n < Math.min(rows.length(),LIMIT); n++) {
            try {
                JSONObject row = rows.getJSONObject(n);
                boolean implicitId = row.isNull("id");
                long id = implicitId ? 0L : id(row.opt("id"));
                if (id < 0 || (id != 0 && (!allowed.containsKey(id) || touched.contains(id)))) {
                    unlinked++;
                    continue;
                }
                List<String> rowNotes = new ArrayList<>();
                Ledger.Item item = card(row, allowed.get(id), turn, rowNotes);
                if (implicitId && allowed.values().stream().anyMatch(saved -> saved.title.equals(item.title))) {
                    unlinked++;
                    continue;
                }
                if (id != 0) touched.add(id);
                cards.add(item);
                notes.addAll(rowNotes);
            } catch (JSONException | DateTimeException | IllegalArgumentException e) { invalid++; }
        }
        if (unlinked > 0) notes.add(unlinked + " 项修改没有唯一对应的记录，请指明要修改的事项。");
        if (invalid > 0) notes.add(invalid + " 项信息不完整，未生成卡片。");
        if (rows.length() > LIMIT) notes.add("本轮处理了前 " + LIMIT + " 项，其余请分批整理。");
        if (reply.isEmpty() && !cards.isEmpty()) reply = "整理出 " + cards.size() + " 张待确认卡片。";
        if (!notes.isEmpty()) reply = (reply + "\n" + String.join("\n",notes)).trim();
        return new Attempt(new Mind.Result(reply,cards), cards.isEmpty() && invalid > 0 && unlinked == 0, "");
    }

    private static Attempt fallback(String text) {
        Mind.Result result = text.isEmpty() ? null : new Mind.Result(
                Mind.clip(text,12000) + "\n\n本轮没有生成整理卡或设置新提醒。", Collections.emptyList());
        return new Attempt(result,true,Mind.clip(text,12000));
    }

    private static long id(Object value) {
        if (!(value instanceof Number || value instanceof String)) return -1;
        String s = value.toString().trim();
        if (!s.matches("[0-9]{1,19}")) return -1;
        try { return Long.parseLong(s); } catch (NumberFormatException e) { return -1; }
    }

    private static Ledger.Item card(JSONObject j, Ledger.Item old, long turn, List<String> notes) throws JSONException {
        Ledger.Item i = old == null ? new Ledger.Item() : Organizer.item(Organizer.json(old));
        if (old == null) i.source = turn;
        if (old == null || j.has("title")) i.title = Mind.required(j,"title",180);
        if (old == null || j.has("kind")) i.kind = kind(Mind.required(j,"kind",16));
        if (!Organizer.KINDS.contains(i.kind)) throw new JSONException("事项类型待确认");
        if (!j.isNull("detail")) {
            if (!(j.opt("detail") instanceof String s)) throw new JSONException("详情须为文字");
            i.detail = Mind.clip(s,12000);
        }
        if (!j.isNull("category") && !"".equals(j.opt("category"))) i.category = Mind.required(j,"category",32);
        else if (old == null) i.category = switch(i.kind) {
            case "habit" -> "习惯"; case "checklist" -> "清单"; case "course" -> "学习/课程"; case "idea" -> "灵感笔记";
            default -> Pocket.category(i.title);
        };
        if (!j.isNull("done")) i.done = j.getBoolean("done");
        JSONObject meta = Organizer.object(i.metadata);
        copy(j,meta,COMMON);
        if (i.kind.equals("course")) copy(j,meta,COURSE);
        if (i.kind.equals("habit")) copy(j,meta,"clock","frequency","advance");
        if (i.kind.equals("checklist")) copy(j,meta,"checks");
        if (meta.opt("tags") instanceof String tag)
            meta.put("tags",tag.trim().isEmpty() ? new JSONArray() : new JSONArray().put(tag.trim()));
        JSONArray checks = meta.optJSONArray("checks");
        if (checks != null) for (int n=0;n<checks.length();n++)
            if (checks.opt(n) instanceof String text) checks.put(n,new JSONObject().put("text",text).put("done",false));
        JSONObject previous = old == null ? new JSONObject() : Organizer.object(old.metadata);
        for (String key : new String[]{"startAt","endAt","planDate"}) {
            if (!j.isNull(key) && !meta.optString(key).isEmpty()) {
                String time = meta.getString(key).trim();
                try {
                    if (key.equals("planDate")) {
                        meta.put(key,LocalDate.parse(time).toString());
                    } else if (time.matches("\\d{4}-\\d{2}-\\d{2}")) {
                        LocalDate day = LocalDate.parse(time);
                        if (!meta.has("planDate")) meta.put("planDate",day.toString());
                        meta.remove(key);
                        notes.add("「"+i.title+"」的"+(key.equals("startAt")?"开始":"结束")+"日期为 "+time+"，具体时刻待确认。");
                    } else meta.put(key,dateTime(time).toLocalDateTime().toString());
                } catch (DateTimeException invalid) {
                    meta.put(key,previous.opt(key));
                    notes.add("请核对「"+i.title+"」的计划日期或起止时间。");
                }
            }
        }
        if (j.has("remindAt")) {
            if (j.isNull("remindAt")) i.due = 0;
            else {
                String value = j.getString("remindAt").trim();
                try { i.due = dateTime(value).toInstant().toEpochMilli(); }
                catch (DateTimeException | ArithmeticException e) {
                    try {
                        LocalDate day = LocalDate.parse(value);
                        if (!meta.has("planDate")) meta.put("planDate",day.toString());
                    } catch (DateTimeParseException ignored) {}
                    notes.add("「"+i.title+"」的提醒时间需要确认，"+(i.due==0?"暂未设定提醒。":"已保留原提醒。"));
                }
            }
        }
        Mind.validateMetadata(meta);
        i.metadata = meta.toString();
        return i;
    }

    private static void copy(JSONObject from, JSONObject to, String... keys) throws JSONException {
        for (String key:keys) if (from.has(key)) {
            if (from.isNull(key)) to.remove(key); else to.put(key,from.get(key));
        }
    }

    private static ZonedDateTime dateTime(String value) {
        String iso = value.trim().replace(' ','T');
        ZoneId zone = ZoneId.systemDefault();
        try { return OffsetDateTime.parse(iso).atZoneSameInstant(zone); }
        catch (DateTimeParseException e) { return LocalDateTime.parse(iso).atZone(zone); }
    }

    private static String kind(String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "待办" -> "task"; case "日程" -> "event"; case "课程" -> "course";
            case "灵感" -> "idea"; case "笔记" -> "note"; case "习惯" -> "habit";
            case "清单" -> "checklist"; default -> name.toLowerCase(Locale.ROOT);
        };
    }
}
