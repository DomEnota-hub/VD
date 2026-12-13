package com.domenota.arcanum

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

internal fun importIssue(state:String,code:String?):Pair<String,String> = when(code){
    "DUPLICATE_SKIPPED_ACTIVE","DUPLICATE_ACTIVE" -> "Дубликат" to "При проверке обнаружен такой же файл в медиатеке."
    "DUPLICATE_SKIPPED_IN_TRASH","DUPLICATE_IN_TRASH" -> "Дубликат в корзине" to "При проверке совпадающий файл находился в корзине Арканума."
    "DUPLICATE_SKIPPED" -> "Дубликат" to "Файл уже был найден. Старый журнал не сохранил его расположение."
    "DUPLICATE_UNVERIFIED" -> "Совпадение не подтверждено" to "Найдена похожая запись, но проверка существующего файла не прошла."
    "BATCH_CANCELLED" -> "Отменено" to "Оставшаяся очередь была отменена."
    "LOW_SPACE" -> "Недостаточно места" to "Освободите место и повторите импорт."
    "SOURCE_PERMISSION" -> "Нет доступа" to "Разрешите чтение исходного файла повторно."
    "SOURCE_UNAVAILABLE" -> "Файл недоступен" to "Исходник не найден или провайдер не отвечает."
    "STAGING_SOURCE_CONFLICT" -> "Исходник изменился" to "Промежуточная копия не совпадает с текущим источником."
    "COPY_OR_VERIFY_FAILED" -> "Ошибка чтения или проверки" to "Не удалось скопировать или подтвердить целостность файла."
    "PRIVATE_FILE_UNVERIFIED","COMMITTED_CHECK_FAILED" -> "Ошибка проверки копии" to "Безопасное завершение операции не подтверждено."
    "IMPORT_STATE_ERROR" -> "Ошибка импорта" to "Не удалось завершить операцию. Повторите попытку."
    "SOURCE_DELETE_NOT_ENABLED","MOVE_SOURCE_SKIPPED","DUPLICATE_KEEP_BOTH_SOURCE_RETAINED" -> "Исходник сохранён" to "Файл не удалён из источника."
    else -> if(state=="SKIPPED")"Пропущено" to "Причина не сохранена." else "Ошибка" to "Подробная причина не сохранена."
}

@Composable
internal fun ImportResultCounts(saved:Int,skipped:Int,failed:Int,retained:Int=0,waiting:Int=0,pendingRemoval:Int=0){
    val green=Color(0xFF519D72);val gold=Color(0xFFC89A42);val red=MaterialTheme.colorScheme.error
    val values=listOf(Triple(saved,"Сохранено",green),Triple(skipped,"Пропущено",gold),Triple(failed,"Ошибки",red))
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Row(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(6.dp))){
            values.filter{it.first>0}.forEach{(n,_,color)->Box(Modifier.weight(n.toFloat()).fillMaxHeight().background(color))}
        }
        Row(Modifier.fillMaxWidth()){
            values.forEach{(n,label,color)->Column(Modifier.weight(1f)){
                Text(n.toString(),Modifier.fillMaxWidth(),color=color,style=MaterialTheme.typography.headlineSmall,textAlign=TextAlign.Center)
                Text(label,Modifier.fillMaxWidth(),style=MaterialTheme.typography.bodySmall,textAlign=TextAlign.Center)
            }}
        }
        if(pendingRemoval>0)Text("Ожидают удаления: $pendingRemoval",style=MaterialTheme.typography.bodySmall)
        if(retained>0)Text("Исходники сохранены: $retained",style=MaterialTheme.typography.bodySmall)
        if(waiting>0)Text("Ожидают решения: $waiting",style=MaterialTheme.typography.bodySmall)
    }
}
