
package com.omarjaloul.mosaedalbae
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.content.FileProvider
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.util.UUID

data class Product(
    val name: String,
    val price: Int,
    val unit: String,
    var imagePath: String = "",
    val barcode: String = ""
)
data class SaleItem(
    val productName: String,
    val unitPrice: Int,
    val unit: String,
    val quantity: Double,
    val barcode: String = ""
) {
    val lineTotal: Double
        get() = unitPrice * quantity
}

data class SaleRecord(
    val saleDate: Long,
    val items: List<SaleItem>,
    val total: Double,
    val ownerName: String = ""
)
class MainActivity : Activity() {

    private val products = mutableListOf<Product>()
    private val sales = mutableListOf<SaleRecord>()
    private val currentCart = mutableListOf<SaleItem>()
    private var selectedSaleProduct: Product? = null
    private lateinit var productList: LinearLayout
    private lateinit var imagePreview: ImageView
    private lateinit var nameInput: EditText
    private lateinit var barcodeInput: EditText
    private var selectedImagePath: String? = null
    private var pendingProductIndex: Int? = null
    private var cameraImagePath: String? = null

private fun openBackupPicker() {
    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "application/zip"
        putExtra(
            Intent.EXTRA_TITLE,
            "قائمة_السلع_نسخة_احتياطية.zip"
        )
    }
    startActivityForResult(intent, BACKUP_REQUEST)
}
private fun openRestorePicker() {
    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "*/*"
        putExtra(
            Intent.EXTRA_MIME_TYPES,
            arrayOf("application/zip", "application/x-zip-compressed")
        )
    }
    startActivityForResult(intent, RESTORE_REQUEST)
}

private fun createBackup(uri: Uri) {
    // تجهيز بيانات السلع
    val array = JSONArray()
    val imageFiles = mutableListOf<Pair<String, File>>()

    products.forEachIndexed { index, product ->
        val obj = JSONObject()
        obj.put("name", product.name)
        obj.put("price", product.price)
        obj.put("unit", product.unit)
        obj.put("barcode", product.barcode)

        var imageEntry = ""

        if (product.imagePath.isNotBlank()) {
            val imageFile = File(product.imagePath)

            if (!imageFile.isFile) {
                throw Exception(
                    "صورة السلعة ${product.name} غير موجودة"
                )
            }

            imageEntry = "images/image_$index.jpg"
            imageFiles.add(Pair(imageEntry, imageFile))
        }

        obj.put("imageEntry", imageEntry)
        array.put(obj)
    }

    // إنشاء ملف ZIP
    val output = contentResolver.openOutputStream(uri)
        ?: throw Exception("تعذر فتح ملف الحفظ")

    ZipOutputStream(output).use { zip ->
        zip.putNextEntry(ZipEntry("products.json"))
        zip.write(array.toString().toByteArray(Charsets.UTF_8))
        zip.closeEntry()

        imageFiles.forEach { (entryName, file) ->
            zip.putNextEntry(ZipEntry(entryName))
            file.inputStream().use { input ->
                input.copyTo(zip)
            }
            zip.closeEntry()
        }
    }

    Toast.makeText(
        this,
        "تم حفظ قائمة السلع وصورها بنجاح",
        Toast.LENGTH_LONG
    ).show()
}


private fun restoreBackup(uri: Uri) {
    val entries = mutableMapOf<String, ByteArray>()
    var totalSize = 0L

    val input = contentResolver.openInputStream(uri)
        ?: throw Exception("تعذر قراءة ملف النسخة الاحتياطية")

    ZipInputStream(input).use { zip ->
        var entry = zip.nextEntry

        while (entry != null) {
            if (entry.isDirectory) {
                throw Exception("مجلد غير متوقع داخل النسخة الاحتياطية")
            }

            val name = entry.name

            if (name != "products.json" &&
                !name.matches(Regex("images/image_\\d+\\.jpg"))
            ) {
                throw Exception("ملف غير معروف داخل النسخة الاحتياطية")
            }

            if (entries.containsKey(name)) {
                throw Exception("ملف مكرر داخل النسخة الاحتياطية")
            }

            val bytes = zip.readBytes()
            totalSize += bytes.size

            if (totalSize > 100L * 1024 * 1024) {
                throw Exception("حجم النسخة الاحتياطية كبير جداً")
            }

            entries[name] = bytes
            zip.closeEntry()
            entry = zip.nextEntry
        }
    }

    val jsonBytes = entries["products.json"]
        ?: throw Exception("قائمة السلع غير موجودة")

    val array = JSONArray(String(jsonBytes, Charsets.UTF_8))

    if (array.length() > 1000) {
        throw Exception("عدد السلع كبير جداً")
    }

    // التحقق من جميع البيانات والصور قبل تغيير القائمة الحالية
    val preparedProducts = mutableListOf<Product>()
    val preparedImages = mutableListOf<Pair<String, ByteArray>>()
    val usedImages = mutableSetOf<String>()

    for (i in 0 until array.length()) {
        val obj = array.getJSONObject(i)

        val name = obj.getString("name")
        val price = obj.getInt("price")
        val unit = obj.getString("unit")
        val barcode = obj.optString("barcode", "")
        val imageEntry = obj.optString("imageEntry", "")

        if (name.isBlank() || price < 0 || unit.isBlank()) {
            throw Exception("بيانات السلعة رقم ${i + 1} غير صحيحة")
        }

        var imagePath = ""

        if (imageEntry.isNotBlank()) {
            if (!imageEntry.matches(
                    Regex("images/image_\\d+\\.jpg")
                )
            ) {
                throw Exception("اسم صورة غير صالح")
            }

            if (!usedImages.add(imageEntry)) {
                throw Exception("صورة مكررة في بيانات السلع")
            }

            val imageBytes = entries[imageEntry]
                ?: throw Exception("صورة السلعة $name غير موجودة")

            val bitmap = BitmapFactory.decodeByteArray(
                imageBytes, 0, imageBytes.size
            ) ?: throw Exception("صورة السلعة $name تالفة")

            bitmap.recycle()

            preparedImages.add(Pair(imageEntry, imageBytes))
        }

        preparedProducts.add(
            Product(name, price, unit, imagePath, barcode)
        )
    }

    // التأكد من عدم وجود صور زائدة
    val archiveImages = entries.keys.filter {
        it.startsWith("images/")
    }.toSet()

    if (archiveImages != usedImages) {
        throw Exception("ملف النسخة يحتوي على صور زائدة أو غير مرتبطة بسلعة")
    }

    // تجهيز الصور في مجلد مؤقت قبل استبدال القائمة
    val tempFolder = File(cacheDir, "restore_temp")
    if (tempFolder.exists()) {
        tempFolder.deleteRecursively()
    }
    if (!tempFolder.mkdirs()) {
        throw Exception("تعذر تجهيز الصور")
    }

    val createdFiles = mutableListOf<File>()

    try {
        val imageFolder = File(filesDir, "product_images")
        if (!imageFolder.exists() && !imageFolder.mkdirs()) {
            throw Exception("تعذر إنشاء مجلد الصور")
        }

        preparedImages.forEachIndexed { index, pair ->
            val tempFile = File(tempFolder, "image_$index.jpg")
            tempFile.writeBytes(pair.second)

            val finalFile = File(
                imageFolder,
                "backup_${UUID.randomUUID()}.jpg"
            )

            if (!tempFile.copyTo(finalFile).exists()) {
                throw Exception("تعذر حفظ إحدى الصور")
            }

            createdFiles.add(finalFile)
            preparedProducts[indexOfImageProduct(preparedProducts, pair.first, array)] =
                preparedProducts[indexOfImageProduct(preparedProducts, pair.first, array)].copy(
                    imagePath = finalFile.absolutePath
                )
        }

        // لا نستبدل القائمة إلا بعد تجهيز جميع الصور
        val oldProducts = products.toList()

        products.clear()
        products.addAll(preparedProducts)

        try {
            saveProducts()
        } catch (e: Exception) {
            products.clear()
            products.addAll(oldProducts)
            throw e
        }

        renderProducts()

        Toast.makeText(
            this,
            "تم استيراد السلع وصورها بنجاح",
            Toast.LENGTH_LONG
        ).show()

    } catch (e: Exception) {
        createdFiles.forEach { it.delete() }
        throw e
    } finally {
        tempFolder.deleteRecursively()
    }
}

    private val units = arrayOf("قطعة", "كغ", "غرام", "لتر", "متر")

    companion object {
        private const val CAMERA_REQUEST = 101
        private const val GALLERY_REQUEST = 102
        private const val BACKUP_REQUEST = 103
        private const val RESTORE_REQUEST = 104
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        loadProducts()
loadSales()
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
nameInput = EditText(this).apply {
   hint = "اسم السلعة"
    textSize = 17f
}
barcodeInput = EditText(this).apply {
    hint = "رقم الباركود"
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

        imagePreview = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(120, 120)
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.LTGRAY)
        }

        val cameraButton = Button(this).apply {
            text = "📷 تصوير السلعة"
            setOnClickListener {
                pendingProductIndex = null
                openCamera()
            }
        }

        val galleryButton = Button(this).apply {
            text = "🖼 اختيار صورة من المعرض"
            setOnClickListener {
                pendingProductIndex = null
                openGallery()
            }
        }
val qrButton = Button(this).apply {
    text = "📷 مسح QR Code"
    textSize = 18f
    setTextColor(Color.WHITE)
    setBackgroundTintList(
        android.content.res.ColorStateList.valueOf(
            Color.rgb(35, 100, 180)
        )
    )
    setPadding(20, 16, 20, 16)
    setOnClickListener {
        scanQRCode()
    }
}
       val addButton = Button(this).apply {
           
    text = "➕ إضافة"
    textSize = 15f
    setTextColor(Color.WHITE)
    setBackgroundTintList(
        android.content.res.ColorStateList.valueOf(
            Color.rgb(20, 130, 75)
        )
    )
    setPadding(12, 8, 12, 8)
}
val priceRow = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    layoutDirection = View.LAYOUT_DIRECTION_RTL
}

priceRow.addView(
    priceInput,
    LinearLayout.LayoutParams(
        0,
        LinearLayout.LayoutParams.WRAP_CONTENT,
        1f
    )
)

priceRow.addView(
    addButton,
    LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )
)

val salesButton = Button(this).apply {
    text = "💰 تسجيل المبيعات"
    setOnClickListener {
        createSalesInterface()
    }
}
val backupButton = Button(this).apply {
    text = "💾 حفظ قائمة السلع"
    textSize = 17f
    setOnClickListener {
        openBackupPicker()
    }
}

val restoreButton = Button(this).apply {
    text = "📂 استيراد قائمة السلع"
    textSize = 17f
    setOnClickListener {
        openRestorePicker()
    }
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
        root.addView(barcodeInput)
        root.addView(priceRow) 
        root.addView(unitSpinner)
        root.addView(imagePreview)
       root.addView(cameraButton)
       root.addView(galleryButton)
       root.addView(qrButton)
        root.addView(salesButton)
        root.addView(backupButton)
        root.addView(restoreButton)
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
    val barcode = barcodeInput.text.toString().trim()
    val priceValue = priceInput.text.toString().toIntOrNull()

    if (name.isEmpty()) {
        nameInput.error = "أدخل اسم السلعة"
        return@setOnClickListener
    }

    if (priceValue == null || priceValue <= 0) {
        priceInput.error = "أدخل سعراً صحيحاً"
        return@setOnClickListener
    }

    val price = priceValue

    // منع تكرار رقم الباركود
    if (barcode.isNotEmpty() && products.any {
        it.barcode.equals(barcode, ignoreCase = true)
    }) {
        barcodeInput.error = "هذا الباركود مسجل مسبقاً"
        return@setOnClickListener
    }

    // إجراء تسجيل السلعة
    val registerProduct = {

        products.add(
            Product(
                name,
                price,
                unitSpinner.selectedItem.toString(),
                selectedImagePath ?: "",
                barcode
            )
        )

        saveProducts()
        renderProducts()

        nameInput.text.clear()
        barcodeInput.text.clear()
        priceInput.text.clear()

        selectedImagePath = null
        imagePreview.setImageDrawable(null)

        Toast.makeText(
            this,
            "تمت إضافة السلعة بنجاح",
            Toast.LENGTH_SHORT
        ).show()
    }

    // البحث عن سلع لها الاسم نفسه
    val sameNameProducts = products.filter {
        it.name.trim().equals(name, ignoreCase = true)
    }

    if (sameNameProducts.isNotEmpty()) {

        val existingDetails = sameNameProducts.joinToString("\n") {
            "• ${it.name} — ${it.price} دج / ${it.unit}"
        }

        AlertDialog.Builder(this)
            .setTitle("هذه السلعة مسجلة مسبقاً")
            .setMessage(
                "اسم السلعة: $name\n\n" +
                "الأسعار المسجلة:\n$existingDetails\n\n" +
                "السعر الجديد: $price دج\n\n" +
                "هل تريد تأكيد تسجيل السلعة؟"
            )
            .setPositiveButton("تأكيد التسجيل") { _, _ ->
                registerProduct()
            }
            .setNegativeButton("إلغاء", null)
            .show()

           } else {

        registerProduct()
    }
}
val developerLabel = TextView(this).apply {
    text = "تطوير وبرمجة: بوضباف عمر جلول التل ملوزة"
    textSize = 12f
    gravity = Gravity.CENTER
    setTextColor(Color.GRAY)
    setPadding(0, 8, 0, 0)
}

root.addView(developerLabel)
    setContentView(root)
    renderProducts()
}
private fun createSalesInterface() {

    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(20, 20, 20, 20)
        setBackgroundColor(Color.WHITE)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

    val title = TextView(this).apply {
        text = "تسجيل المبيعات"
        textSize = 25f
        gravity = Gravity.CENTER
        setTextColor(Color.rgb(20, 100, 70))
    }

    val backButton = Button(this).apply {
        text = "العودة إلى إدارة السلع"
        setOnClickListener {
            createInterface()
        }
    }
val historyButton = Button(this).apply {
    text = "📚 سجل الفواتير"
    setOnClickListener {
        showSalesHistory()
    }
}
    val productSpinner = Spinner(this)

    val productLabels = products.map {
        "${it.name} — ${it.price} دج / ${it.unit}"
    }

    val productAdapter = ArrayAdapter(
        this,
        android.R.layout.simple_spinner_item,
        productLabels
    )

    productAdapter.setDropDownViewResource(
        android.R.layout.simple_spinner_dropdown_item
    )

    productSpinner.adapter = productAdapter

    val quantityInput = EditText(this).apply {
        hint = "الكمية المباعة"
        inputType =
            android.text.InputType.TYPE_CLASS_NUMBER or
            android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
    }

    val scanButton = Button(this).apply {
        text = "📷 مسح باركود السلعة"
        setOnClickListener {
            scanBarcodeForSale(productSpinner)
        }
    }

    val addItemButton = Button(this).apply {
        text = "إضافة إلى الفاتورة"
    }

    val cartTitle = TextView(this).apply {
        text = "السلع في الفاتورة"
        textSize = 20f
        setTextColor(Color.rgb(20, 100, 70))
        setPadding(0, 15, 0, 10)
    }

    val cartContainer = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
    }

    val cartScroll = ScrollView(this)
    cartScroll.addView(cartContainer)

    val totalText = TextView(this).apply {
        textSize = 21f
        setTextColor(Color.rgb(20, 100, 70))
        gravity = Gravity.CENTER
        setPadding(0, 15, 0, 15)
    }

    fun refreshCart() {

        cartContainer.removeAllViews()

        currentCart.forEachIndexed { index, item ->

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(5, 10, 5, 10)
            }

            val info = TextView(this).apply {
                text =
                    "${item.productName}\n" +
                    "الكمية: ${item.quantity} ${item.unit}\n" +
                    "السعر: ${item.unitPrice} دج\n" +
                    "الإجمالي: ${item.lineTotal} دج"

                textSize = 15f
                setTextColor(Color.BLACK)
            }

            val removeButton = Button(this).apply {
                text = "حذف"

                setOnClickListener {
                    currentCart.removeAt(index)
                    refreshCart()
                }
            }

            row.addView(
                info,
                LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            )

            row.addView(removeButton)

            cartContainer.addView(row)
        }

        val total = currentCart.sumOf {
            it.lineTotal
        }

        totalText.text = "الإجمالي: $total دج"
    }

    addItemButton.setOnClickListener {

        if (products.isEmpty()) {
            Toast.makeText(
                this,
                "لا توجد سلع مسجلة",
                Toast.LENGTH_SHORT
            ).show()
            return@setOnClickListener
        }

        val selectedIndex = productSpinner.selectedItemPosition

        if (selectedIndex !in products.indices) {
            return@setOnClickListener
        }

        val quantity = quantityInput.text.toString()
            .trim()
            .replace(',', '.')
            .toDoubleOrNull()

        if (quantity == null || quantity <= 0) {
            quantityInput.error = "أدخل كمية صحيحة"
            return@setOnClickListener
        }

        val product = products[selectedIndex]

        currentCart.add(
            SaleItem(
                productName = product.name,
                unitPrice = product.price,
                unit = product.unit,
                quantity = quantity,
                barcode = product.barcode
            )
        )

        quantityInput.text.clear()
        refreshCart()

        Toast.makeText(
            this,
            "تمت إضافة السلعة إلى الفاتورة",
            Toast.LENGTH_SHORT
        ).show()
    }

  val saveButton = Button(this).apply {
    text = "حفظ الفاتورة"

    setOnClickListener {

        if (currentCart.isEmpty()) {
            Toast.makeText(
                this@MainActivity,
                "الفاتورة فارغة",
                Toast.LENGTH_SHORT
            ).show()
        } else {

            val ownerInput = EditText(this@MainActivity).apply {
                hint = "أدخل اسم صاحب الفاتورة"
                setSingleLine(true)
            }

            val dialog = AlertDialog.Builder(this@MainActivity)
                .setTitle("حفظ الفاتورة")
                .setMessage("ما اسم صاحب الفاتورة؟")
                .setView(ownerInput)
                .setPositiveButton("حفظ", null)
                .setNegativeButton("إلغاء", null)
                .create()

            dialog.setOnShowListener {

                dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setOnClickListener {

                        val ownerName =
                            ownerInput.text.toString().trim()

                        if (ownerName.isEmpty()) {

                            ownerInput.error =
                                "أدخل اسم صاحب الفاتورة"

                        } else {

                            val total = currentCart.sumOf {
                                it.lineTotal
                            }

                            sales.add(
                                SaleRecord(
                                    saleDate = System.currentTimeMillis(),
                                    items = currentCart.toList(),
                                    total = total,
                                    ownerName = ownerName
                                )
                            )

                            saveSales()

                            currentCart.clear()
                            refreshCart()

                            dialog.dismiss()

                            Toast.makeText(
                                this@MainActivity,
                                "تم حفظ الفاتورة بنجاح",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
            }

            dialog.show()
        }
    }
}
        
    root.addView(title)
    root.addView(backButton)
    root.addView(historyButton)
    root.addView(productSpinner)
    root.addView(quantityInput)
    root.addView(scanButton)
    root.addView(addItemButton)
    root.addView(cartTitle)

    root.addView(
        cartScroll,
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        )
    )

    root.addView(totalText)
    root.addView(saveButton)

    setContentView(root)
    refreshCart()
}
private fun showSalesHistory() {

    if (sales.isEmpty()) {
        AlertDialog.Builder(this)
            .setTitle("سجل الفواتير")
            .setMessage("لا توجد فواتير محفوظة حتى الآن.")
            .setPositiveButton("موافق", null)
            .show()
        return
    }

    val dateFormat = java.text.SimpleDateFormat(
        "yyyy/MM/dd - HH:mm",
        java.util.Locale.getDefault()
    )

    val sortedSales = sales.withIndex()
        .sortedByDescending { it.value.saleDate }

  val invoiceLabels = sortedSales.map { entry ->

    val sale = entry.value

    "فاتورة رقم ${entry.index + 1}\n" +
    "صاحب الفاتورة: ${sale.ownerName}\n" +
    "${dateFormat.format(java.util.Date(sale.saleDate))}\n" +
    "الإجمالي: ${sale.total} دج"
}
    AlertDialog.Builder(this)
        .setTitle("الفواتير المحفوظة")
        .setItems(invoiceLabels.toTypedArray()) { _, position ->

            val entry = sortedSales[position]

          showSaleDetails(
    entry.value,
    entry.index + 1,
    entry.index,
    dateFormat
)
        }
        .setNegativeButton("إغلاق", null)
        .show()
}

private fun showSaleDetails(
    sale: SaleRecord,
    invoiceNumber: Int,
    saleIndex: Int,
    dateFormat: java.text.SimpleDateFormat
)
    {

    val details = StringBuilder()

    details.append("رقم الفاتورة: $invoiceNumber\n")
    details.append("صاحب الفاتورة: ${sale.ownerName}\n")
    details.append(
        "التاريخ: ${dateFormat.format(java.util.Date(sale.saleDate))}\n\n"
    )

    sale.items.forEachIndexed { index, item ->

        details.append("${index + 1}. ${item.productName}\n")
        details.append("الكمية: ${item.quantity} ${item.unit}\n")
        details.append("سعر الوحدة: ${item.unitPrice} دج\n")
        details.append("المجموع: ${item.lineTotal} دج\n\n")
    }

    details.append("----------------------\n")
    details.append("الإجمالي النهائي: ${sale.total} دج")

 AlertDialog.Builder(this)
    .setTitle("تفاصيل الفاتورة")
    .setMessage(details.toString())
    .setPositiveButton("رجوع", null)
    .setNegativeButton("حذف الفاتورة") { _, _ ->

        AlertDialog.Builder(this)
            .setTitle("تأكيد الحذف")
            .setMessage("هل أنت متأكد من حذف هذه الفاتورة؟")
            .setPositiveButton("نعم، احذف") { _, _ ->

                sales.removeAt(saleIndex)

                saveSales()

                Toast.makeText(
                    this,
                    "تم حذف الفاتورة بنجاح",
                    Toast.LENGTH_SHORT
                ).show()

                showSalesHistory()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }
    .show()
}
private fun startGoogleBarcodeScan(
    onBarcodeRead: (String) -> Unit
) {

    val options = GmsBarcodeScannerOptions.Builder()
        .setBarcodeFormats(
            Barcode.FORMAT_QR_CODE,
            Barcode.FORMAT_EAN_13,
            Barcode.FORMAT_EAN_8,
            Barcode.FORMAT_UPC_A,
            Barcode.FORMAT_UPC_E,
            Barcode.FORMAT_CODE_128,
            Barcode.FORMAT_CODE_39,
            Barcode.FORMAT_CODE_93,
            Barcode.FORMAT_ITF
        )
        .build()

    val scanner = GmsBarcodeScanning.getClient(this, options)
    val client = ModuleInstall.getClient(this)

    fun openScanner() {

        scanner.startScan()
            .addOnSuccessListener { barcode ->

                val result = barcode.rawValue

                if (!result.isNullOrBlank()) {
                    onBarcodeRead(result)
                } else {
                    Toast.makeText(
                        this,
                        "لم يتم العثور على محتوى في الرمز",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .addOnCanceledListener {
                Toast.makeText(
                    this,
                    "تم إلغاء المسح",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .addOnFailureListener { e ->
                AlertDialog.Builder(this)
                    .setTitle("خطأ في الماسح")
                    .setMessage(e.toString())
                    .setPositiveButton("موافق", null)
                    .show()
            }
    }

    client.areModulesAvailable(scanner)
        .addOnSuccessListener { availability ->

            if (availability.areModulesAvailable()) {

                openScanner()

            } else {

                val listener = object : InstallStatusListener {

                    override fun onInstallStatusUpdated(
                        update: ModuleInstallStatusUpdate
                    ) {

                        when (update.installState) {

                            ModuleInstallStatusUpdate.InstallState.STATE_COMPLETED -> {

                                client.unregisterListener(this)

                                Toast.makeText(
                                    this@MainActivity,
                                    "اكتمل تثبيت الماسح، جارٍ فتح الكاميرا",
                                    Toast.LENGTH_LONG
                                ).show()

                                openScanner()
                            }

                            ModuleInstallStatusUpdate.InstallState.STATE_FAILED -> {

                                client.unregisterListener(this)

                                Toast.makeText(
                                    this@MainActivity,
                                    "فشل تثبيت مكوّن الماسح",
                                    Toast.LENGTH_LONG
                                ).show()
                            }

                            ModuleInstallStatusUpdate.InstallState.STATE_CANCELED -> {

                                client.unregisterListener(this)
                            }
                        }
                    }
                }

                val request = ModuleInstallRequest.newBuilder()
                    .addApi(scanner)
                    .setListener(listener)
                    .build()

                client.installModules(request)
                    .addOnSuccessListener { response ->

                        if (response.areModulesAlreadyInstalled()) {

                            openScanner()

                        } else {

                            Toast.makeText(
                                this,
                                "جارٍ تنزيل مكوّن الماسح، انتظر اكتمال التثبيت",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                    .addOnFailureListener { e ->

                        Toast.makeText(
                            this,
                            "تعذر تثبيت الماسح: ${e.message}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
            }
        }
        .addOnFailureListener { e ->

            Toast.makeText(
                this,
                "تعذر التحقق من الماسح: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
}
private fun scanBarcodeForSale(productSpinner: Spinner) {

    if (products.isEmpty()) {
        Toast.makeText(
            this,
            "لا توجد سلع مسجلة",
            Toast.LENGTH_SHORT
        ).show()
        return
    }

    startGoogleBarcodeScan { result ->

        val index = products.indexOfFirst {
            it.barcode.equals(result, ignoreCase = true)
        }

        if (index >= 0) {

            productSpinner.setSelection(index)

            Toast.makeText(
                this,
                "تم اختيار: ${products[index].name}",
                Toast.LENGTH_LONG
            ).show()

        } else {

            AlertDialog.Builder(this)
                .setTitle("السلعة غير موجودة")
                .setMessage("هذا الباركود غير مسجل ضمن السلع.")
                .setPositiveButton("موافق", null)
                .show()
        }
    }
}

   
private fun scanQRCode() {

    startGoogleBarcodeScan { result ->

        barcodeInput.setText(result)

        barcodeInput.setSelection(
            barcodeInput.text.length
        )

        val matchingProduct = products.firstOrNull {
            it.barcode.equals(result, ignoreCase = true)
        }

        if (matchingProduct != null) {

            AlertDialog.Builder(this)
                .setTitle("تم العثور على السلعة")
                .setMessage(
                    "اسم السلعة: ${matchingProduct.name}\n" +
                    "السعر: ${matchingProduct.price} دج\n" +
                    "الوحدة: ${matchingProduct.unit}\n" +
                    "الباركود: ${matchingProduct.barcode}"
                )
                .setPositiveButton("موافق", null)
                .show()

        } else {

            Toast.makeText(
                this,
                "هذا الباركود غير مسجل، يمكنك إضافة السلعة",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
    private fun openCamera() {

        try {
            val picturesDir = getExternalFilesDir("Pictures")
                ?: throw Exception("مجلد الصور غير متوفر")

            if (!picturesDir.exists()) {
                picturesDir.mkdirs()
            }

            val imageFile = File(
                picturesDir,
                "product_${UUID.randomUUID()}.jpg"
            )

            cameraImagePath = imageFile.absolutePath

            val uri = FileProvider.getUriForFile(
                this,
                "$packageName.provider",
                imageFile
            )

            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                clipData = ClipData.newUri(
                    contentResolver,
                    "Product image",
                    uri
                )
            }

            startActivityForResult(intent, CAMERA_REQUEST)

        } catch (e: Exception) {
            cameraImagePath = null

            Toast.makeText(
                this,
                "تعذر فتح الكاميرا: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun openGallery() {

        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }

        startActivityForResult(intent, GALLERY_REQUEST)
    }

    @Deprecated("Using activity result for camera and gallery")
   
override fun onActivityResult(
    requestCode: Int,
    resultCode: Int,
    data: Intent?
) {
    super.onActivityResult(requestCode, resultCode, data)

    if (requestCode == CAMERA_REQUEST) {
        val path = cameraImagePath
        cameraImagePath = null

        if (resultCode == Activity.RESULT_OK &&
            path != null &&
            File(path).exists()
        ) {
            applySelectedImage(path)
        } else {
            path?.let { File(it).delete() }
        }
    }

    if (requestCode == GALLERY_REQUEST &&
        resultCode == Activity.RESULT_OK
    ) {
        val uri = data?.data ?: return

        try {
            val path = copyGalleryImage(uri)
            applySelectedImage(path)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "تعذر حفظ الصورة",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    if (requestCode == BACKUP_REQUEST &&
        resultCode == Activity.RESULT_OK
    ) {
        val uri = data?.data
        if (uri != null) {
            try {
                createBackup(uri)
            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    "تعذر إنشاء النسخة الاحتياطية: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    if (requestCode == RESTORE_REQUEST &&
        resultCode == Activity.RESULT_OK
    ) {
        val uri = data?.data
        if (uri != null) {
            AlertDialog.Builder(this)
                .setTitle("استيراد قائمة السلع")
                .setMessage(
                    "سيتم استبدال قائمة السلع الحالية بالقائمة الموجودة في النسخة الاحتياطية. لن تتغير المبيعات والفواتير. هل تريد المتابعة؟"
                )
                .setPositiveButton("استيراد") { _, _ ->
                    try {
                        restoreBackup(uri)
                    } catch (e: Exception) {
                        Toast.makeText(
                            this,
                            "تعذر استيراد النسخة: ${e.message}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                .setNegativeButton("إلغاء", null)
                .show()
        }
    }
}


    private fun copyGalleryImage(uri: Uri): String {

        val directory = File(filesDir, "product_images")

        if (!directory.exists()) {
            directory.mkdirs()
        }

        val destination = File(
            directory,
            "image_${UUID.randomUUID()}.jpg"
        )

        contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "تعذر قراءة الصورة" }

            FileOutputStream(destination).use { output ->
                input.copyTo(output)
            }
        }

        return destination.absolutePath
    }

    private fun applySelectedImage(path: String) {

        val index = pendingProductIndex

        if (index != null &&
            index in products.indices
        ) {
            val oldPath = products[index].imagePath

            products[index].imagePath = path

            if (oldPath != path) {
                deleteImageFile(oldPath)
            }

            saveProducts()
            renderProducts()

            pendingProductIndex = null

            Toast.makeText(
                this,
                "تم تغيير صورة السلعة",
                Toast.LENGTH_SHORT
            ).show()

        } else {
            selectedImagePath = path
            showImage(imagePreview, path)
        }
    }

    private fun showImage(view: ImageView, path: String) {

        try {
            val file = File(path)

            if (!file.exists()) {
                view.setImageDrawable(null)
                return
            }

            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }

            BitmapFactory.decodeFile(path, options)

            options.inSampleSize = calculateSampleSize(
                options.outWidth,
                options.outHeight
            )

            options.inJustDecodeBounds = false

            val bitmap = BitmapFactory.decodeFile(path, options)

            view.setImageBitmap(bitmap)

        } catch (e: Exception) {
            view.setImageDrawable(null)
        }
    }

    private fun calculateSampleSize(
        width: Int,
        height: Int
    ): Int {

        var sample = 1
        val maxSize = 400

        while (
            width / sample > maxSize ||
            height / sample > maxSize
        ) {
            sample *= 2
        }

        return sample
    }

    private fun renderProducts() {

        productList.removeAllViews()

        products.forEachIndexed { index, product ->

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(8, 12, 8, 12)
            }

            val image = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(85, 85)
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(Color.LTGRAY)
            }

            if (product.imagePath.isNotEmpty()) {
                showImage(image, product.imagePath)
            }

          val info = TextView(this).apply {
    text = "${product.name}\n" +
           "${product.price} دج / ${product.unit}" +
           if (product.barcode.isNotEmpty())
               "\nالباركود: ${product.barcode}"
           else ""

    textSize = 16f
    setTextColor(Color.BLACK)
}

            val changeImageButton = Button(this).apply {
                text = "الصورة"

                setOnClickListener {
                    pendingProductIndex = index

                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("تغيير صورة السلعة")
                        .setItems(
                            arrayOf("التصوير بالكاميرا", "اختيار من المعرض")
                        ) { _, choice ->
                            if (choice == 0) {
                                openCamera()
                            } else {
                                openGallery()
                            }
                        }
                        .show()
                }
            }

            val deleteButton = Button(this).apply {
                text = "حذف"

                setOnClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("حذف السلعة")
                        .setMessage("هل تريد حذف ${product.name}؟")
                        .setPositiveButton("نعم") { _, _ ->

                            val oldPath = product.imagePath

                            products.removeAt(index)
                            deleteImageFile(oldPath)

                            saveProducts()
                            renderProducts()
                        }
                        .setNegativeButton("إلغاء", null)
                        .show()
                }
            }

            row.addView(image)

            row.addView(
                info,
                LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            )

            row.addView(changeImageButton)
            row.addView(deleteButton)

            productList.addView(row)

            val divider = View(this).apply {
                setBackgroundColor(Color.LTGRAY)
            }

            productList.addView(
                divider,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    1
                )
            )
        }
    }

    private fun deleteImageFile(path: String) {

        if (path.isEmpty()) return

        try {
            val file = File(path)

            val internalDirectory = File(filesDir, "product_images")
            val externalDirectory = getExternalFilesDir("Pictures")

            val internalPath = internalDirectory.canonicalPath
            val externalPath = externalDirectory?.canonicalPath

            val filePath = file.canonicalPath

            if (
                filePath.startsWith("$internalPath${File.separator}") ||
                (externalPath != null &&
                    filePath.startsWith("$externalPath${File.separator}"))
            ) {
                file.delete()
            }

        } catch (e: Exception) {
            // Ignore file deletion errors
        }
    }
private fun saveSales() {

    val array = JSONArray()

    sales.forEach { sale ->

        val saleObject = JSONObject()

        saleObject.put("saleDate", sale.saleDate)
        saleObject.put("total", sale.total)
        saleObject.put("ownerName", sale.ownerName)

        val itemsArray = JSONArray()

        sale.items.forEach { item ->

            val itemObject = JSONObject()

            itemObject.put("productName", item.productName)
            itemObject.put("unitPrice", item.unitPrice)
            itemObject.put("unit", item.unit)
            itemObject.put("quantity", item.quantity)
            itemObject.put("barcode", item.barcode)

            itemsArray.put(itemObject)
        }

        saleObject.put("items", itemsArray)
        array.put(saleObject)
    }

    getSharedPreferences("sales", MODE_PRIVATE)
        .edit()
        .putString("records", array.toString())
        .apply()
}

private fun loadSales() {

    val data = getSharedPreferences("sales", MODE_PRIVATE)
        .getString("records", "[]") ?: "[]"

    try {

        val array = JSONArray(data)

        for (i in 0 until array.length()) {

            val saleObject = array.getJSONObject(i)
            val itemsArray = saleObject.getJSONArray("items")

            val items = mutableListOf<SaleItem>()

            for (j in 0 until itemsArray.length()) {

                val itemObject = itemsArray.getJSONObject(j)

                items.add(
                    SaleItem(
                        productName = itemObject.getString("productName"),
                        unitPrice = itemObject.getInt("unitPrice"),
                        unit = itemObject.getString("unit"),
                        quantity = itemObject.getDouble("quantity"),
                        barcode = itemObject.optString("barcode", "")
                    )
                )
            }

            sales.add(
             SaleRecord(
    saleDate = saleObject.getLong("saleDate"),
    items = items,
    total = saleObject.getDouble("total"),
    ownerName = saleObject.optString("ownerName", "")
)
            )
        }

    } catch (e: Exception) {
        sales.clear()
    }
}
    private fun saveProducts() {

        val array = JSONArray()

        products.forEach {

            val obj = JSONObject()

            obj.put("name", it.name)
            obj.put("price", it.price)
            obj.put("unit", it.unit)
            obj.put("imagePath", it.imagePath)
            obj.put("barcode", it.barcode)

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
    obj.getString("unit"),
    obj.optString("imagePath", ""),
    obj.optString("barcode", "")
)
                )
            }

        } catch (e: Exception) {
            products.clear()
        }
    }
}
