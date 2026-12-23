package com.stardust.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import android.widget.Toast
import com.stardust.app.ui.starmap.StarMapRoute

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            val container = (application as StardustApp).container
            StarMapRoute(
                container = container,
                onAddStarClick = {
                    Toast.makeText(
                        this@MainActivity,
                        "秒记浮层将在下一片接入",
                        Toast.LENGTH_SHORT,
                    ).show()
                },
            )
        }
    }
}
