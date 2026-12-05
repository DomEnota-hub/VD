package com.domenota.arcanum

import java.math.BigDecimal

internal fun secondsLabel(ms: Long)=BigDecimal.valueOf(ms,3).stripTrailingZeros().toPlainString()
internal fun parseSeconds(text: String): Long?=runCatching {text.trim().replace(',','.').toBigDecimal().multiply(BigDecimal(1000)).longValueExact()}.getOrNull()
internal fun timeLabel(ms: Long): String {
    val seconds=ms.coerceAtLeast(0)/1000;val hours=seconds/3600
    return (if(hours>0)"$hours:" else "")+(seconds/60%60).toString().padStart(2,'0')+":"+(seconds%60).toString().padStart(2,'0')
}
