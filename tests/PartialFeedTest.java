package com.cybrdelic.antigravity;
import org.json.*;
public final class PartialFeedTest {
    static JSONObject row(String id,String provider) throws Exception {
        return new JSONObject().put("id",id).put("provider",provider);
    }
    static JSONObject feed(String status,JSONArray rows, String warning) throws Exception {
        return new JSONObject().put("feedStatus",status).put("conversations",rows)
          .put("providerHistoryErrors",warning.isEmpty()?new JSONArray():new JSONArray().put(warning));
    }
    static void eq(boolean ok,String message) {if(!ok)throw new AssertionError(message);}
    static boolean has(JSONObject feed,String id) {
        JSONArray a=feed.optJSONArray("conversations");
        for(int i=0;i<a.length();i++)if(id.equals(a.optJSONObject(i).optString("id")))return true;
        return false;
    }
    public static void main(String[] args) throws Exception {
        JSONObject old=feed("ready",new JSONArray().put(row("g1","gemini")).put(row("g2","gemini")).put(row("c1","codex")),"");
        JSONObject now=feed("partial",new JSONArray().put(row("g1","gemini")).put(row("c2","codex")),"Antigravity is still syncing");
        JSONObject merged=ApiClient.mergePartialFeed(now,old);
        eq(merged.optJSONArray("conversations").length()==3,"dedupe and retain only delayed provider");
        eq(has(merged,"g2")&&!has(merged,"c1"),"Gemini retained, complete Codex authoritative");
        JSONObject recovered=feed("ready",new JSONArray().put(row("g1","gemini")),"");
        eq(ApiClient.mergePartialFeed(recovered,merged).optJSONArray("conversations").length()==1,"complete feed removes stale rows");
        JSONObject empty=feed("partial",new JSONArray(),"Antigravity is still syncing");
        eq(ApiClient.mergePartialFeed(empty,old).optJSONArray("conversations").length()==2,"empty partial keeps affected history");
        System.out.println("Partial-feed regression: 4 assertions passed");
    }
}
