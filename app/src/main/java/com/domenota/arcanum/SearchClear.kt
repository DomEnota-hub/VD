package com.domenota.arcanum
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable

@Composable internal fun SearchClear(value:String,enabled:Boolean=true,onClear:()->Unit){
    if(value.isNotEmpty())IconButton(onClick=onClear,enabled=enabled){Icon(Icons.Default.Close,"Очистить поиск")}
}
