package com.multify.traderpro.ui.screens
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
@Composable
internal fun DisclosureSection(title:String,initiallyExpanded:Boolean=false,content:@Composable ColumnScope.()->Unit){
    var expanded by rememberSaveable(title){mutableStateOf(initiallyExpanded)}
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
        TextButton(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){
            Text(if(expanded)"Hide $title" else "Show $title",modifier=Modifier.weight(1f))
            Text(if(expanded)"−" else "+")
        }
        if(expanded)Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
    }
}
