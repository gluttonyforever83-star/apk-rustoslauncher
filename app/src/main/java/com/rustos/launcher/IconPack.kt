package com.rustos.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** Набор иконок: appfilter.xml читается один раз, найденные ресурсы кэшируются. */
class IconPack private constructor(
    private val pkg: String,
    private val res: Resources,
    private val map: Map<String, String>
) {
    private val resourceIds = HashMap<String, Int>()

    fun icon(component: ComponentName): Drawable? {
        val name = map[component.flattenToString()] ?: return null
        val id = resourceIds.getOrPut(name) {
            val drawable = res.getIdentifier(name, "drawable", pkg)
            if (drawable != 0) drawable else res.getIdentifier(name, "mipmap", pkg)
        }
        if (id == 0) return null
        return runCatching { res.getDrawable(id, null) }.getOrNull()
    }

    companion object {
        private val ACTIONS = listOf(
            "org.adw.launcher.THEMES",
            "com.novalauncher.THEME",
            "com.gau.go.launcherex.theme"
        )

        /** Пакет -> название. */
        fun installed(context: Context): List<Pair<String, String>> {
            val pm = context.packageManager
            return ACTIONS.flatMap { pm.queryIntentActivities(Intent(it), 0) }
                .distinctBy { it.activityInfo.packageName }
                .map { it.activityInfo.packageName to it.activityInfo.applicationInfo.loadLabel(pm).toString() }
                .sortedBy { it.second.lowercase() }
        }

        /** null, если набор удалён или в нём нет читаемого appfilter.xml. */
        fun load(context: Context, pkg: String): IconPack? = runCatching {
            val res = context.packageManager.getResourcesForApplication(pkg)
            val map = HashMap<String, String>()
            val xmlId = res.getIdentifier("appfilter", "xml", pkg)
            if (xmlId != 0) {
                val parser = res.getXml(xmlId)
                try { parse(parser, map) } finally { parser.close() }
            } else {
                res.assets.open("appfilter.xml").use { stream ->
                    val parser = XmlPullParserFactory.newInstance().newPullParser()
                    parser.setInput(stream, null)
                    parse(parser, map)
                }
            }
            if (map.isEmpty()) null else IconPack(pkg, res, map)
        }.getOrNull()

        private fun parse(parser: XmlPullParser, map: MutableMap<String, String>) {
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG || parser.name != "item") continue
                val raw = parser.getAttributeValue(null, "component") ?: continue
                val drawable = parser.getAttributeValue(null, "drawable") ?: continue
                // ComponentInfo{pkg/.Class} и pkg/full.Class приводятся к одному виду
                val flat = raw.trim().removePrefix("ComponentInfo{").removeSuffix("}")
                val component = ComponentName.unflattenFromString(flat) ?: continue
                map[component.flattenToString()] = drawable
            }
        }
    }
}
