package app.rinmado.palette

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource

@Composable
internal fun ActionIcon(action: String, modifier: Modifier, tint: Color = MaterialTheme.colorScheme.primary) {
    val resource = when (action) {
        "camera" -> R.drawable.action_camera
        "light" -> R.drawable.action_light
        "volume" -> R.drawable.action_volume
        "sound" -> R.drawable.action_sound
        "notices" -> R.drawable.action_notices
        "settings" -> R.drawable.action_settings
        "apps" -> R.drawable.action_apps
        "battery" -> R.drawable.action_battery
        else -> R.drawable.rinmado_mark
    }
    Icon(painterResource(resource), contentDescription = null, modifier = modifier,
        tint = tint)
}
