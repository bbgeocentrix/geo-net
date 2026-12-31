package bb.geo.net.app

import org.json.JSONArray
import org.json.JSONObject

/** name, search address (without https://), suggestion address of the same engine. */
class Engine(val name: String, val search: String, val suggest: String)

private const val G = "suggestqueries.google.com/complete/search?client=firefox&ie=utf-8&oe=utf-8"

val ENGINES = listOf(
  Engine("Google", "google.com/search?q=", "$G&q="),
  Engine("DuckDuckGo", "duckduckgo.com/?q=", "duckduckgo.com/ac/?type=list&q="),
  Engine("Bing", "bing.com/search?q=", "api.bing.com/osjson.aspx?query="),
  Engine("Yahoo", "search.yahoo.com/search?p=", "search.yahoo.com/sugg/ff?output=fxjson&command="),
  Engine("Startpage", "startpage.com/sp/search?query=", "startpage.com/osuggestions?q="),
  Engine("Brave", "search.brave.com/search?q=", "search.brave.com/api/suggest?q="),
  Engine("Ecosia", "ecosia.org/search?q=", "ac.ecosia.org/autocomplete?type=list&q="),
  Engine("Qwant", "qwant.com/?q=", "api.qwant.com/v3/suggest?client=opensearch&q="),
  Engine("Yandex", "yandex.com/search/?text=", "suggest.yandex.com/suggest-ff.cgi?part="),
  Engine("Baidu", "baidu.com/s?wd=", "suggestion.baidu.com/su?action=opensearch&ie=utf-8&wd="),
  Engine("Seznam", "search.seznam.cz/?q=", "suggest.seznam.cz/fulltext_ff?phrase="),
  Engine("Kagi", "kagi.com/search?q=", "kagi.com/api/autosuggest?q="),
  Engine("Swisscows", "swisscows.com/web?query=", "api.swisscows.com/suggest?query="),
  Engine("Wikipedia", "en.wikipedia.org/w/index.php?search=", "en.wikipedia.org/w/api.php?action=opensearch&search="),
  Engine("Wiktionary", "en.wiktionary.org/w/index.php?search=", "en.wiktionary.org/w/api.php?action=opensearch&search="),
  Engine("YouTube", "youtube.com/results?search_query=", "$G&ds=yt&q="),
  Engine("Google Images", "google.com/search?tbm=isch&q=", "$G&ds=i&q="),
  Engine("Google News", "news.google.com/search?q=", "$G&ds=n&q="),
  Engine("Google Shopping", "google.com/search?tbm=shop&q=", "$G&ds=sh&q="),
  Engine("Amazon", "amazon.com/s?k=", "completion.amazon.com/search/complete?search-alias=aps&mkt=1&q=")
)

/** Reads the usual suggestion reply shapes. */
fun parseSuggestions(raw: String): List<String> {
  val t = raw.trim()
  val a: JSONArray = if (t.startsWith("{")) JSONObject(t).getJSONObject("data").getJSONArray("items")
    else JSONArray(t).let { it.optJSONArray(1) ?: it }
  return (0 until a.length()).mapNotNull { i ->
    when (val x = a.get(i)) {
      is String -> x
      is JSONObject -> x.optString("phrase", x.optString("value")).ifEmpty { null }
      else -> null
    }
  }.take(6)
}
