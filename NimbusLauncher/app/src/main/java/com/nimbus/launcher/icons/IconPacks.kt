package com.nimbus.launcher.icons

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import org.xmlpull.v1.XmlPullParser

/** Support for ADW/Nova-style icon packs (appfilter.xml). */
class IconPacks(private val ctx: Context) {
    data class Pack(val pkg: String, val label: String)

    private var loadedPkg: String? = null
    private var res: Resources? = null
    private val map = HashMap<String, String>()

    fun installed(): List<Pack> {
        val pm = ctx.packageManager
        val found = LinkedHashMap<String, Pack>()
        for (action in listOf("org.adw.launcher.THEMES", "com.novalauncher.THEME", "com.gau.go.launcherex.theme")) {
            val list = try { pm.queryIntentActivities(Intent(action), PackageManager.GET_META_DATA) } catch (e: Exception) { emptyList() }
            for (ri in list) {
                val pkg = ri.activityInfo.packageName
                if (!found.containsKey(pkg)) found[pkg] = Pack(pkg, ri.loadLabel(pm).toString())
            }
        }
        return found.values.sortedBy { it.label.lowercase() }
    }

    @Synchronized
    fun load(pkg: String) {
        if (pkg == loadedPkg) return
        map.clear(); res = null; loadedPkg = pkg
        if (pkg.isEmpty()) return
        try {
            val r = ctx.packageManager.getResourcesForApplication(pkg)
            res = r
            val id = r.getIdentifier("appfilter", "xml", pkg)
            if (id != 0) {
                val parser = r.getXml(id)
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG && parser.name == "item") {
                        val comp = parser.getAttributeValue(null, "component")
                        val draw = parser.getAttributeValue(null, "drawable")
                        if (comp != null && draw != null) {
                            val flat = comp.removePrefix("ComponentInfo{").removeSuffix("}")
                            map[flat] = draw
                        }
                    }
                    ev = parser.next()
                }
                parser.close()
            } else {
                // Some packs ship appfilter.xml in assets
                val stream = ctx.packageManager.getResourcesForApplication(pkg).assets.open("appfilter.xml")
                val parser = android.util.Xml.newPullParser()
                parser.setInput(stream, "UTF-8")
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG && parser.name == "item") {
                        val comp = parser.getAttributeValue(null, "component")
                        val draw = parser.getAttributeValue(null, "drawable")
                        if (comp != null && draw != null) map[comp.removePrefix("ComponentInfo{").removeSuffix("}")] = draw
                    }
                    ev = parser.next()
                }
                stream.close()
            }
        } catch (e: Exception) {
            map.clear()
        }
    }

    @Synchronized
    fun drawableFor(cn: ComponentName, density: Int): Drawable? {
        val r = res ?: return null
        val pkg = loadedPkg ?: return null
        val name = map[cn.flattenToString()] ?: map[cn.flattenToShortString()] ?: return null
        val id = r.getIdentifier(name, "drawable", pkg)
        if (id == 0) return null
        return try { r.getDrawableForDensity(id, density, null) } catch (e: Exception) { null }
    }
}
