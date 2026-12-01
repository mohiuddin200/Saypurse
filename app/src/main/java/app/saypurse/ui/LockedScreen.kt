package app.saypurse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun LockedScreen(unlock: () -> Unit) {
    SaypurseScreen {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            BrandMark(tile = 48.dp, nameSize = 32)
            Spacer(Modifier.size(40.dp))
            BigIcon(Icons.Outlined.Fingerprint, size = 88.dp)
            Spacer(Modifier.size(20.dp))
            Text("Saypurse is locked", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.size(6.dp))
            Text("Use your fingerprint or PIN to open it.", color = Saypurse.colors.muted, fontSize = 14.sp)
            Spacer(Modifier.size(32.dp))
            PrimaryButton("Unlock", unlock, Modifier.fillMaxWidth())
        }
    }
}
