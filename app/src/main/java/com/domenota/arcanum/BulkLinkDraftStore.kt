package com.domenota.arcanum

import android.content.Context
import com.domenota.arcanum.database.MaterialLinkRuleEntity
import org.json.JSONObject

internal data class BulkLinkDraftSession(val rule:MaterialLinkRuleEntity,val kind:String="VIDEO",
    val collectionId:String?=null,val collectionName:String="",val original:Boolean=true)

/** Single private editor draft, never part of the active rule table. Synchronous
 * small metadata writes prevent losing the last accepted change when locking. */
internal class BulkLinkDraftStore(context:Context){
    private val prefs=context.applicationContext.getSharedPreferences("bulk_link_editor_draft",Context.MODE_PRIVATE)
    fun hasDraft()=prefs.contains("draft")
    fun save(session:BulkLinkDraftSession){
        val r=session.rule
        val rule=JSONObject().apply{
            put("id",r.id);put("name",r.name);put("template",r.template);put("matchMode",r.matchMode)
            put("digits",r.digits);put("minDigits",r.minDigits ?: JSONObject.NULL);put("maxDigits",r.maxDigits ?: JSONObject.NULL)
            put("letters",r.letters);put("minLetters",r.minLetters ?: JSONObject.NULL);put("maxLetters",r.maxLetters ?: JSONObject.NULL)
            put("symbols",r.symbols);put("allowedSymbols",r.allowedSymbols)
            put("minLength",r.minLength ?: JSONObject.NULL);put("maxLength",r.maxLength ?: JSONObject.NULL)
            put("containsText",r.containsText);put("prefix",r.prefix);put("suffix",r.suffix);put("caseSensitive",r.caseSensitive)
            put("separator",r.separator);put("excludedMediaIds",r.excludedMediaIds)
        }
        val payload=JSONObject().apply{
            put("rule",rule);put("kind",session.kind);put("collectionId",session.collectionId ?: JSONObject.NULL)
            put("collectionName",session.collectionName);put("original",session.original)
        }
        check(prefs.edit().putString("draft",payload.toString()).commit()){"DRAFT_WRITE_FAILED"}
    }
    fun load():BulkLinkDraftSession?{
        val value=prefs.getString("draft",null) ?: return null
        return runCatching{
            val p=JSONObject(value);val r=p.getJSONObject("rule")
            fun integer(key:String)=if(r.isNull(key))null else r.getInt(key)
            BulkLinkDraftSession(MaterialLinkRuleEntity(id=r.getString("id"),name=r.getString("name"),
                template=r.getString("template"),matchMode=r.getString("matchMode"),digits=r.getString("digits"),
                minDigits=integer("minDigits"),maxDigits=integer("maxDigits"),letters=r.getString("letters"),
                minLetters=integer("minLetters"),maxLetters=integer("maxLetters"),symbols=r.getString("symbols"),
                allowedSymbols=r.getString("allowedSymbols"),minLength=integer("minLength"),maxLength=integer("maxLength"),
                containsText=r.getString("containsText"),prefix=r.getString("prefix"),suffix=r.getString("suffix"),
                caseSensitive=r.getBoolean("caseSensitive"),separator=r.getString("separator"),excludedMediaIds=r.getString("excludedMediaIds")),
                p.getString("kind"),if(p.isNull("collectionId"))null else p.getString("collectionId"),
                p.getString("collectionName"),p.getBoolean("original"))
        }.getOrNull()
    }
    fun clear(){check(prefs.edit().remove("draft").commit()){"DRAFT_CLEAR_FAILED"}}
}
