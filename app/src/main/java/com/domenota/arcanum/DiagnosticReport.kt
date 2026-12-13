package com.domenota.arcanum

enum class DiagnosticFormat(val mime: String, val extension: String) {
    MARKDOWN("text/markdown", "md"), JSON("application/json", "json")
}

internal data class DiagnosticBuild(val version: String, val versionCode: Int,
    val commit: String, val sdk: Int, val model: String)

internal fun diagnosticFileName(format:DiagnosticFormat,version:String,now:Long=System.currentTimeMillis()):String {
    val safeVersion=version.replace(Regex("[^A-Za-z0-9._-]"),"_").take(64)
    val time=java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss-SSS",java.util.Locale.ROOT).format(java.util.Date(now))
    return "Arcanum_${safeVersion}_${time}.${format.extension}"
}

internal fun diagnosticReport(format: DiagnosticFormat, build: DiagnosticBuild,
    rows: List<DiagnosticEntry>, dropped: Long, crashDetails: String? = null): String {
    // Whitelist structure; only build metadata and the typed diagnostic vocabulary
    // are exported. No provider exception, raw stack trace, names or source URIs.
    fun quote(value: String) = buildString {
        append('"')
        for (c in value) when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (c.code < 32) append("\\u" + c.code.toString(16).padStart(4, '0')) else append(c)
        }
        append('"')
    }
    fun cell(value: String) = value.replace("|", "/").replace("\r", " ").replace("\n", " ")
    return buildString {
        if (format == DiagnosticFormat.JSON) {
            append("{\"schema\":3,\"version\":").append(quote(build.version))
            append(",\"versionCode\":").append(build.versionCode)
            append(",\"commit\":").append(quote(build.commit))
            append(",\"sdk\":").append(build.sdk)
            append(",\"model\":").append(quote(build.model))
            append(",\"dropped\":").append(dropped)
            append(",\"events\":[")
            rows.forEachIndexed { index, row ->
                if (index > 0) append(',')
                append("{\"time\":").append(row.time)
                append(",\"area\":").append(quote(row.area.name))
                append(",\"event\":").append(quote(row.event.name))
                append(",\"level\":").append(quote(row.event.level.name))
                append(",\"operation\":").append(row.operation?.let { quote(it.toString()) } ?: "null")
                append(",\"value\":").append(row.value?.toString() ?: "null")
                append(",\"total\":").append(row.total?.toString() ?: "null")
                append(",\"durationMs\":").append(row.durationMs?.toString() ?: "null")
                append(",\"version\":").append(row.version?.name?.let(::quote) ?: "null")
                append(",\"versionCode\":").append(row.version?.code?.toString() ?: "null")
                append(",\"commit\":").append(row.version?.commit?.let(::quote) ?: "null")
                append('}')
            }
            append("],\"crashDetails\":").append(crashDetails?.let(::quote) ?: "null").append("}\n")
        } else {
            appendLine("# Arcanum — диагностика")
            appendLine()
            appendLine("- Версия при экспорте: " + cell(build.version) + " (" + build.versionCode + ")")
            appendLine("- SHA: " + cell(build.commit))
            appendLine("- Android SDK: " + build.sdk)
            appendLine("- Устройство: " + cell(build.model))
            appendLine("- Пропущено записей (текущий процесс): " + dropped)
            appendLine()
            if(crashDetails!=null) { appendLine("## Последний сбой"); appendLine("```"); appendLine(crashDetails); appendLine("```") }
            appendLine("| Unix ms | Подсистема | Событие | Уровень | Операция | Значение | Всего | мс | Версия события | Code | SHA |")
            appendLine("|---|---|---|---|---|---|---|---|---|---|---|")
            rows.forEach { row ->
                appendLine("| " + listOf(row.time, row.area.name, row.event.name, row.event.level.name,
                    row.operation ?: "-", row.value ?: "-", row.total ?: "-", row.durationMs ?: "-",
                    row.version?.name ?: "Неизвестна",row.version?.code ?: "-",row.version?.commit ?: "-")
                    .joinToString(" | ") + " |")
            }
        }
    }
}
