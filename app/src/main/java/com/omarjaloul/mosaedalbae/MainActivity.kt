
package com.omarjaloul.mosaedalbae

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject

data class Product(
    val name: String,
    val price: Int,
    val unit: String
)

class MainActivity : Activity() {

    private val products = mutableListOf<Product>()
    private lateinit var productList: LinearLayout
    private val units = arrayOf("قطعة", "كغ", "غرام", "لتر", "متر")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        loadProducts()
        createInterface()
    }

    private fun createInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
            setBackgroundColor(Color.WHITE)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val title = TextView(this).apply {
            text = "مساعد البائع"
            textSize = 27f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(20, 100, 70))
        }

        val subtitle = TextView(this).apply {
            text = "إدارة السلع والأسعار"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.DKGRAY)
        }

        val nameInput = EditText(this).apply {
            hint = "اسم السلعة"
            textSize = 17f
        }

        val priceInput = EditText(this).apply {
            hint = "السعر بالدينار الجزائري"
            inputType = 2
            textSize = 17f
        }

        val unitSpinner = Spinner(this)
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            units
        )
        adapter.setDropDownViewResource(
            android.R.layout.simple_spinner_dropdown_item
        )
        unitSpinner.adapter = adapter

        val addButton = Button(this).apply {
            text = "إضافة السلعة"
        }

        val listTitle = TextView(this).apply {
            text = "السلع المسجلة"
            textSize = 21f
            setTextColor(Color.rgb(20, 100, 70))
            setPadding(0, 20, 0, 10)
        }

        productList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val scroll = ScrollView(this)
        scroll.addView(productList)

        root.addView(title)
        root.addView(subtitle)
        root.addView(nameInput)
        root.addView(priceInput)
        root.addView(unitSpinner)
        root.addView(addButton)
        root.addView(listTitle)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        addButton.setOnClickListener {
            val name = nameInput.text.toString().trim()
            val price = priceInput.text.toString().toIntOrNull()

            if (name.isEmpty()) {
                nameInput.error = "أدخل اسم السلعة"
                return@setOnClickListener
            }

            if (price == null || price <= 0) {
                priceInput.error = "أدخل سعراً صحيحاً"
                return@setOnClickListener
            }

            products.add(
                Product(name, price, unitSpinner.selectedItem.toString())
            )

            saveProducts()
            renderProducts()

            nameInput.text.clear()
            priceInput.text.clear()

            Toast.makeText(
                this,
                "تمت إضافة السلعة بنجاح",
                Toast.LENGTH_SHORT
            ).show()
        }

        setContentView(root)
        renderProducts()
    }

    private fun renderProducts() {
        productList.removeAllViews()

        products.forEachIndexed { index, product ->

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(8, 12, 8, 12)
            }

            val info = TextView(this).apply {
                text = "${product.name}\n${product.price} دج / ${product.unit}"
                textSize = 17f
                setTextColor(Color.BLACK)
            }

            val deleteButton = Button(this).apply {
                text = "حذف"
                setOnClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("حذف السلعة")
                        .setMessage("هل تريد حذف ${product.name}؟")
                        .setPositiveButton("نعم") { _, _ ->
                            products.removeAt(index)
                            saveProducts()
                            renderProducts()
                        }
                        .setNegativeButton("إلغاء", null)
                        .show()
                }
            }

            row.addView(
                info,
                LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            row.addView(deleteButton)

            productList.addView(row)

            val divider = View(this).apply {
                setBackgroundColor(Color.LTGRAY)
            }

            productList.addView(
                divider,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 1
                )
            )
        }
    }

    private fun saveProducts() {
        val array = JSONArray()

        products.forEach {
            val obj = JSONObject()
            obj.put("name", it.name)
            obj.put("price", it.price)
            obj.put("unit", it.unit)
            array.put(obj)
        }

        getSharedPreferences("products", MODE_PRIVATE)
            .edit()
            .putString("items", array.toString())
            .apply()
    }

    private fun loadProducts() {
        val data = getSharedPreferences("products", MODE_PRIVATE)
            .getString("items", "[]") ?: "[]"

        try {
            val array = JSONArray(data)

            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)

                products.add(
                    Product(
                        obj.getString("name"),
                        obj.getInt("price"),
                        obj.getString("unit")
                    )
                )
            }
        } catch (e: Exception) {
            products.clear()
        }
    }
}
