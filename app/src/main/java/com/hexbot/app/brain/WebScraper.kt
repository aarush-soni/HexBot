package com.hexbot.app.brain

import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/**
 * Web search and page reading, with no API key: DuckDuckGo's plain-HTML results page for searching,
 * and Jsoup to pull the readable text out of a page. Everything runs on the phone.
 */
object WebScraper {
    data class Hit(val title: String, val url: String, val snippet: String)
    data class Page(val title: String, val url: String, val text: String)

    fun search(query: String): List<Hit> {
        val doc = Jsoup.connect("https://html.duckduckgo.com/html/")
            .userAgent(Net.BROWSER_UA)
            .timeout(10_000)
            .data("q", query)
            .post()
        val out = ArrayList<Hit>()
        for (r in doc.select("div.result")) {
            if (r.hasClass("result--ad")) continue
            val a = r.selectFirst("a.result__a") ?: continue
            val url = Links.realUrl(a.attr("href")) ?: continue
            out += Hit(a.text(), url, r.selectFirst(".result__snippet")?.text().orEmpty())
            if (out.size >= 5) break
        }
        return out
    }

    fun read(url: String): Page {
        val doc = Jsoup.connect(url)
            .userAgent(Net.BROWSER_UA)
            .timeout(10_000)
            .maxBodySize(1_500_000)
            .followRedirects(true)
            .get()
        return Page(doc.title(), url, readableText(doc))
    }

    /** Paragraph text of the main article, ignoring menus, ads, footers and scripts. */
    fun readableText(doc: Document): String {
        doc.select("script,style,noscript,nav,footer,header,aside,form,iframe,svg,figure,button").remove()
        fun paragraphs(root: org.jsoup.nodes.Element?) =
            root?.select("p, li")?.eachText()?.filter { it.length > 40 }?.joinToString(" ").orEmpty()

        var text = paragraphs(doc.selectFirst("article"))
        if (text.length < 300) text = paragraphs(doc.selectFirst("main"))
        if (text.length < 300) text = paragraphs(doc.body())
        return text
    }
}
