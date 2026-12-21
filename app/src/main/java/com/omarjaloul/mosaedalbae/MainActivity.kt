package com.omarjaloul.mosaedalbae

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.gravity = Gravity.CENTER
        layout.setPadding(24, 24, 24, 24)
        layout.setBackgroundColor(Color.WHITE)

        val title = TextView(this)
        title.text = "مساعد البائع"
        title.textSize = 30f
        title.setTextColor(Color.rgb(20, 100, 70))
        title.gravity = Gravity.CENTER

        val subtitle = TextView(this)
        subtitle.text = "التعرف على السلع وحساب الأسعار"
        subtitle.textSize = 18f
        subtitle.gravity = Gravity.CENTER
        subtitle.setPadding(0, 20, 0, 40)

        layout.addView(title)
        layout.addView(subtitle)

        setContentView(layout)
    }
}
