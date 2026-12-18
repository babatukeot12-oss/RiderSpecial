package com.captainsmartpro.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.database.FirebaseDatabase

class MainActivity : ComponentActivity() {

    private val db by lazy { FirebaseDatabase.getInstance() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF0B0A08)
                ) {
                    CaptainSmartProScreen(
                        onSyncRules = { autoAccept, openRide ->
                            syncRulesToFirebase(autoAccept, openRide)
                        }
                    )
                }
            }
        }
    }

    private fun syncRulesToFirebase(autoAccept: Boolean, openRide: Boolean) {
        db.reference.child("config").child("default_rules").setValue(
            mapOf(
                "autoAccept" to autoAccept,
                "openRideMode" to openRide
            )
        )
    }
    @Composable
    private fun CaptainSmartProScreen(
        onSyncRules: (Boolean, Boolean) -> Unit
    ) {
        var isAdminView by remember { mutableStateOf(false) }
        var autoAcceptOn by remember { mutableStateOf(false) }
        var openRideModeOn by remember { mutableStateOf(false) }
        var todayRides by remember { mutableIntStateOf(0) }
        var todayEarning by remember { mutableIntStateOf(0) }

        val goldColor = Color(0xFFFACC15)
        val cardBg = Color(0xFF16120A)
        val borderGold = Color(0xFFA17A1E)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isAdminView) "Captain Smart Pro • Admin" else "Captain Smart Pro • Rider",
                    color = goldColor,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Button(
                    onClick = { isAdminView = !isAdminView },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = goldColor,
                        contentColor = Color(0xFF120E06)
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(text = if (isAdminView) "RIDER" else "ADMIN", fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatCard(
                    title = "Today Rides",
                    value = "$todayRides",
                    modifier = Modifier.weight(1f),
                    bg = cardBg,
                    border = borderGold,
                    gold = goldColor
                )
                StatCard(
                    title = "Today Earning",
                    value = "₹$todayEarning",
                    modifier = Modifier.weight(1f),
                    bg = cardBg,
                    border = borderGold,
                    gold = goldColor
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cardBg, RoundedCornerShape(12.dp))
                    .border(1.dp, borderGold, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Ride Controls",
                    color = goldColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "Auto Accept Engine", color = Color.White)
                    Switch(
                        checked = autoAcceptOn,
                        onCheckedChange = {
                            autoAcceptOn = it
                            onSyncRules(autoAcceptOn, openRideModeOn)
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "Open Ride Mode", color = Color(0xFFFDE047))
                    Switch(
                        checked = openRideModeOn,
                        onCheckedChange = {
                            openRideModeOn = it
                            onSyncRules(autoAcceptOn, openRideModeOn)
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = {
                    todayRides += 1
                    todayEarning += 120
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = goldColor,
                    contentColor = Color(0xFF120E06)
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(text = "Test Ride Entry (+₹120)", fontWeight = FontWeight.Bold)
            }
        }
    }

    @Composable
    private fun StatCard(
        title: String,
        value: String,
        modifier: Modifier = Modifier,
        bg: Color,
        border: Color,
        gold: Color
    ) {
        Box(
            modifier = modifier
                .background(bg, RoundedCornerShape(12.dp))
                .border(1.dp, border, RoundedCornerShape(12.dp))
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text = title, color = Color(0xFFE5D8B0), fontSize = 12.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = value, color = gold, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
 
