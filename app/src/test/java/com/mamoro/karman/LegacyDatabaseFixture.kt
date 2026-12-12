package com.mamoro.karman

import android.content.ContentValues
import android.content.Context
import org.json.JSONObject

/** Build a genuine older schema, rather than relabelling a newer database's version. */
internal fun recreateLegacyDatabase(context:Context, helper:LedgerDb, version:Int) {
    require(version in 1..4)
    val backup=JSONObject(helper.exportJson())
    val schema=mutableListOf<Pair<String,String>>()
    helper.readableDatabase.rawQuery("SELECT name,sql FROM sqlite_master WHERE sql IS NOT NULL AND name NOT LIKE 'sqlite_%' AND name!='android_metadata' ORDER BY type DESC",null).use {c->
        while(c.moveToNext()) {
            val name=c.getString(0)
            if(version<4 && name.contains("template_tags")) continue
            if(version<3 && (name in setOf("categories","tags","entry_tags") || name.contains("entry_tags"))) continue
            var sql=c.getString(1)
            if(name=="entries") sql=sql.replace(Regex(",\\s*rate_micros INTEGER"),"")
            if(version<2 && name=="accounts") sql=sql.replace(Regex(",\\s*bank_group TEXT NOT NULL DEFAULT '', card_last4 TEXT NOT NULL DEFAULT ''"),"")
            schema.add(name to sql)
        }
    }
    helper.close();context.deleteDatabase("karman_v1.db")
    context.openOrCreateDatabase("karman_v1.db",0,null).use {old->
        schema.forEach {old.execSQL(it.second)}
        val tables=listOf("accounts","entries","goals","plans","budgets","templates","bonds","lots","coupons","preferences","categories","tags","entry_tags","template_tags")
        tables.filter {(version>=4 || it!="template_tags") && (version>=3 || it !in setOf("categories","tags","entry_tags"))}.forEach {table->
            val rows=backup.getJSONArray(table)
            for(i in 0 until rows.length()) {
                val row=rows.getJSONObject(i);val cv=ContentValues()
                row.keys().forEach {key->
                    if(table=="entries" && key=="rate_micros") return@forEach
                    if(version<2 && table=="accounts" && key in setOf("bank_group","card_last4")) return@forEach
                    when(val v=row.get(key)) {
                        JSONObject.NULL -> cv.putNull(key)
                        is Number ->cv.put(key,v.toLong())
                        else ->cv.put(key,v.toString())
                    }
                }
                old.insertOrThrow(table,null,cv)
            }
        }
        old.version=version
    }
}
