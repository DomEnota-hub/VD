package com.domenota.arcanum.database

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import java.net.URI
import java.net.URLEncoder
import java.util.Locale

/** No user regex, executable code or SQL. Counts use ASCII decimal digits and Unicode letters. */
@Entity(tableName="material_link_rules")
data class MaterialLinkRuleEntity(
    @PrimaryKey val id:String,val name:String="",val template:String="",
    val matchMode:String="ALL",val digits:String="YES",val minDigits:Int?=4,val maxDigits:Int?=5,
    val letters:String="NO",val minLetters:Int?=null,val maxLetters:Int?=null,
    val symbols:String="NO",val allowedSymbols:String="_-",val minLength:Int?=null,val maxLength:Int?=null,
    val containsText:String="",val prefix:String="",val suffix:String="",val caseSensitive:Boolean=false,
    @ColumnInfo(defaultValue="'/'") val separator:String="/",
    @ColumnInfo(defaultValue="''") val excludedMediaIds:String=""
){
    fun excludedIds():Set<String> = if(excludedMediaIds.isEmpty())emptySet() else excludedMediaIds.split('\n').toSet()
    fun withExclusions(ids:Set<String>)=copy(excludedMediaIds=ids.sorted().joinToString("\n"))
    fun accepts(mediaId:String,value:String)=mediaId !in excludedIds() && matches(value)
    fun renderLink(identifier:String)=renderMaterialLink(template,identifier,separator)
    /** Convert the common legacy suffix templates for display without changing their result.
     * Complex old templates remain compatible until the owner replaces the address. */
    fun forSimpleEditor():MaterialLinkRuleEntity{
        if(!template.endsWith("{id}"))return this
        val base=template.removeSuffix("{id}")
        if(base.endsWith("/") && !base.endsWith("//"))return copy(template=base.dropLast(1),separator="/")
        if(base.endsWith("_") || base.endsWith("-"))return copy(template=base.dropLast(1),separator=base.takeLast(1))
        return copy(template=base,separator="")
    }
    fun validate(){
        require(id.isNotBlank() && id.length<=100 && name.trim().length in 1..120)
        require(matchMode in setOf("ALL","ANY") && listOf(digits,letters,symbols).all{it in setOf("ANY","YES","NO")})
        val bounds=listOfNotNull((minDigits to maxDigits).takeIf{digits!="NO"},(minLetters to maxLetters).takeIf{letters!="NO"},minLength to maxLength)
        for((min,max) in bounds){
            require((min==null || min in 0..250) && (max==null || max in 0..250) && (min==null || max==null || min<=max))
        }
        require(digits!="YES" || maxDigits!=0);require(letters!="YES" || maxLetters!=0)
        require(allowedSymbols.length<=80 && allowedSymbols.all{!it.isLetterOrDigit() && !it.isISOControl() && !it.isWhitespace()})
        require(listOf(containsText,prefix,suffix).all{it.length<=120 && it.none(Char::isISOControl)})
        require(separator in setOf("/","","_","-"))
        val excluded=excludedIds()
        require(excluded.size<=10000 && excluded.all{it.isNotBlank() && it.length<=160 && it.none(Char::isISOControl)})
        require(renderLink("sample123")!=null)
    }

    fun matches(value:String):Boolean{
        if(value.isBlank() || value.length>250 || value.any(Char::isISOControl))return false
        val numbers=value.count{it in '0'..'9'}
        val alpha=value.count{it.isLetter()}
        val special=value.filter{it !in '0'..'9' && !it.isLetter()}
        val checks=mutableListOf<Boolean>()
        fun presence(state:String,count:Int)=when(state){"YES"->count>0;"NO"->count==0;else->true}
        fun range(n:Int,min:Int?,max:Int?)=(min==null || n>=min) && (max==null || n<=max)
        if(digits!="ANY" || minDigits!=null || maxDigits!=null)checks+=presence(digits,numbers) && (digits=="NO" || range(numbers,minDigits,maxDigits))
        if(letters!="ANY" || minLetters!=null || maxLetters!=null)checks+=presence(letters,alpha) && (letters=="NO" || range(alpha,minLetters,maxLetters))
        // Character policy always gates the match. Do not count a satisfied
        // prohibition as an OR-clause: it would make nearly every plain name match.
        if(!presence(symbols,special.length))return false
        if(symbols!="NO" && allowedSymbols.isNotEmpty() && special.any{it !in allowedSymbols})return false
        if(minLength!=null || maxLength!=null)checks+=range(value.length,minLength,maxLength)
        if(containsText.isNotEmpty())checks+=value.contains(containsText,ignoreCase=!caseSensitive)
        if(prefix.isNotEmpty())checks+=value.startsWith(prefix,ignoreCase=!caseSensitive)
        if(suffix.isNotEmpty())checks+=value.endsWith(suffix,ignoreCase=!caseSensitive)
        return if(checks.isEmpty())true else if(matchMode=="ALL")checks.all{it} else checks.any{it}
    }
}
@Entity(tableName="material_link_undo",foreignKeys=[ForeignKey(entity=MediaEntity::class,
    parentColumns=["id"],childColumns=["mediaId"],onDelete=ForeignKey.CASCADE)])
data class MaterialLinkUndoEntity(@PrimaryKey val mediaId:String,val url:String)

data class MaterialLinkCandidate(val id:String,val title:String,val originalName:String,val kind:String,val url:String?)
data class MaterialLinkProposal(val candidate:MaterialLinkCandidate,val url:String)
enum class MaterialLinkState { MATCHED, NO_MATCH, CONFLICT, INVALID, EXISTING }
data class MaterialLinkResult(val candidate:MaterialLinkCandidate,val identifier:String,val state:MaterialLinkState,
    val url:String?=null,val ruleNames:List<String> = emptyList())

private val mediaExtensions=setOf("mp4","m4v","mkv","webm","avi","mov","3gp","3g2","mpeg","mpg","ts","flv","wmv","asf",
    "jpg","jpeg","png","gif","webp","bmp","heic","heif","avif","tif","tiff","pdf","m2ts","mts","vob","ogv","f4v")
fun materialLinkIdentifier(value:String):String{
    val dot=value.lastIndexOf('.')
    return if(dot>0 && value.substring(dot+1).lowercase(Locale.ROOT) in mediaExtensions)value.substring(0,dot) else value
}

/** A new rule uses literal text plus the selected separator. A bare two-label
 * domain gets the requested www prefix; explicit schemes, existing subdomains,
 * ports and arbitrary text are not rewritten. */
fun simpleMaterialLinkBase(raw:String):String{
    val base=raw.trim()
    val host=base.substringBefore('/').substringBefore('?').substringBefore('#')
    val bareDomain=Regex("^[A-Za-z0-9-]+\\.[A-Za-z][A-Za-z0-9-]*$")
    return if(bareDomain.matches(host))"www."+base else base
}

fun newMaterialLinkRule(id:String)=MaterialLinkRuleEntity(id,name="Правило",digits="ANY",
    minDigits=null,maxDigits=null,letters="ANY",symbols="ANY",allowedSymbols="")

fun renderMaterialLink(template:String,identifier:String,separator:String="/"):String?{
    if(identifier.isBlank() || identifier in setOf(".","..") || identifier.length>250 || identifier.any(Char::isISOControl))return null
    val token="{id}"
    val clean=template.trim()
    if(clean.length>2048)return null
    val at=clean.indexOf(token)
    val encoded=URLEncoder.encode(identifier,"UTF-8").replace("+","%20").replace("*","%2A")
    if(at<0){
        if(separator !in setOf("/","","_","-") || validMaterialSourceUrl(clean)==null)return null
        val normalized=simpleMaterialLinkBase(clean)
        val base=if(separator=="/")normalized.trimEnd('/') else normalized
        return validMaterialSourceUrl(base+separator+encoded)
    }
    if(clean.indexOf(token,at+token.length)>=0)return null
    val marker="ARCANUM_ID_TOKEN_8731"
    if(marker in clean)return null
    val probe=runCatching{URI(clean.replace(token,marker))}.getOrNull() ?: return null
    if(probe.scheme!=null && !probe.scheme.equals("http",true) && !probe.scheme.equals("https",true))return null
    if(probe.rawAuthority?.contains(marker)==true || probe.rawFragment?.contains(marker)==true ||
        (probe.rawPath?.contains(marker)!=true && probe.rawQuery?.contains(marker)!=true))return null
    val value=validMaterialSourceUrl(clean.replace(token,encoded)) ?: return null
    val uri=runCatching{URI(value)}.getOrNull() ?: return null
    if(uri.rawAuthority!=probe.rawAuthority || uri.scheme!=probe.scheme)return null
    return value
}

fun evaluateMaterialLink(candidate:MaterialLinkCandidate,rules:List<MaterialLinkRuleEntity>,originalName:Boolean):MaterialLinkResult{
    val id=materialLinkIdentifier(if(originalName)candidate.originalName else candidate.title)
    if(candidate.url!=null)return MaterialLinkResult(candidate,id,MaterialLinkState.EXISTING,candidate.url)
    val matched=rules.filter{it.accepts(candidate.id,id)}
    val names=matched.map{it.name}
    if(matched.isEmpty())return MaterialLinkResult(candidate,id,MaterialLinkState.NO_MATCH)
    val urls=matched.map{runCatching{it.validate();it.renderLink(id)}.getOrNull()}
    if(urls.any{it==null})return MaterialLinkResult(candidate,id,MaterialLinkState.INVALID,ruleNames=names)
    val distinct=urls.distinct()
    return if(distinct.size==1)MaterialLinkResult(candidate,id,MaterialLinkState.MATCHED,distinct.single(),names)
    else MaterialLinkResult(candidate,id,MaterialLinkState.CONFLICT,ruleNames=names)
}
