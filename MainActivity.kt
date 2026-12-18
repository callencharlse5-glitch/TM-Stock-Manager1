package com.tmcyber.stockmanager

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

 data class Product(val id: Long, val name: String, val sku: String, val qty: Int,
                    val buy: Double, val sell: Double, val alert: Int)

class StockDb(ctx: android.content.Context) : SQLiteOpenHelper(ctx, "tm_stock.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE products(
            id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, sku TEXT,
            qty INTEGER NOT NULL DEFAULT 0, buy REAL NOT NULL DEFAULT 0,
            sell REAL NOT NULL DEFAULT 0, alert INTEGER NOT NULL DEFAULT 5)""")
        db.execSQL("""CREATE TABLE movements(
            id INTEGER PRIMARY KEY AUTOINCREMENT, product_id INTEGER, type TEXT,
            qty INTEGER, unit_price REAL, unit_cost REAL, total REAL, created_at TEXT)""")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { }

    fun products(): List<Product> {
        val out = mutableListOf<Product>()
        readableDatabase.rawQuery("SELECT * FROM products ORDER BY name COLLATE NOCASE", null).use { c ->
            while (c.moveToNext()) out.add(Product(c.getLong(0), c.getString(1), c.getString(2) ?: "",
                c.getInt(3), c.getDouble(4), c.getDouble(5), c.getInt(6)))
        }
        return out
    }
    fun skuExists(sku: String, exceptId: Long = -1L): Boolean {
        if (sku.isBlank()) return false
        readableDatabase.rawQuery("SELECT 1 FROM products WHERE sku=? COLLATE NOCASE AND id<>? LIMIT 1",
            arrayOf(sku.trim(), exceptId.toString())).use { return it.moveToFirst() }
    }
    fun addProduct(name: String, sku: String, qty: Int, buy: Double, sell: Double, alert: Int): Long {
        val v = ContentValues().apply {
            put("name", name.trim()); put("sku", sku.trim()); put("qty", qty)
            put("buy", buy); put("sell", sell); put("alert", alert)
        }
        return writableDatabase.insert("products", null, v)
    }
    fun updateProduct(id: Long, name: String, sku: String, qty: Int, buy: Double, sell: Double, alert: Int): Boolean {
        val v = ContentValues().apply {
            put("name", name.trim()); put("sku", sku.trim()); put("qty", qty)
            put("buy", buy); put("sell", sell); put("alert", alert)
        }
        return writableDatabase.update("products", v, "id=?", arrayOf(id.toString())) > 0
    }
    fun canDeleteProduct(id: Long): Boolean {
        readableDatabase.rawQuery("SELECT 1 FROM movements WHERE product_id=? LIMIT 1", arrayOf(id.toString())).use {
            return !it.moveToFirst()
        }
    }
    fun deleteProduct(id: Long): Boolean = writableDatabase.delete("products", "id=?", arrayOf(id.toString())) > 0

    fun movement(productId: Long, type: String, qty: Int, price: Double): Boolean {
        if (qty <= 0 || !price.isFinite() || price < 0 || (type != "SALE" && type != "PURCHASE")) return false
        val db = writableDatabase
        db.beginTransaction()
        try {
            val stock = db.rawQuery("SELECT qty,buy FROM products WHERE id=?", arrayOf(productId.toString())).use { c ->
                if (!c.moveToFirst()) return false
                c.getInt(0) to c.getDouble(1)
            }
            val oldQty = stock.first
            val oldBuy = stock.second
            if (type == "SALE" && oldQty < qty) return false
            val newQty = if (type == "SALE") oldQty - qty else oldQty + qty
            val newBuy = if (type == "PURCHASE" && newQty > 0)
                ((oldQty.toDouble() * oldBuy) + (qty.toDouble() * price)) / newQty else oldBuy
            db.execSQL("UPDATE products SET qty=?, buy=? WHERE id=?", arrayOf(newQty, newBuy, productId))
            val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            val v = ContentValues().apply {
                put("product_id", productId); put("type", type); put("qty", qty)
                put("unit_price", price); put("unit_cost", if (type == "SALE") oldBuy else price)
                put("total", qty.toDouble() * price); put("created_at", now)
            }
            if (db.insert("movements", null, v) == -1L) return false
            db.setTransactionSuccessful()
            return true
        } finally { db.endTransaction() }
    }
    fun totals(): DoubleArray {
        val a = DoubleArray(4)
        readableDatabase.rawQuery("""
            SELECT COALESCE(SUM(CASE WHEN type='SALE' THEN total ELSE 0 END),0),
            COALESCE(SUM(CASE WHEN type='PURCHASE' THEN total ELSE 0 END),0),
            COALESCE(SUM(CASE WHEN type='SALE' THEN (unit_price-unit_cost)*qty ELSE 0 END),0),
            COUNT(CASE WHEN type='SALE' THEN 1 END) FROM movements
        """, null).use { if (it.moveToFirst()) for (i in 0..3) a[i] = it.getDouble(i) }
        return a
    }
    fun stockValue(): Double = products().sumOf { it.qty.toDouble() * it.buy }
    fun recent(): List<String> {
        val out = mutableListOf<String>()
        readableDatabase.rawQuery("""SELECT COALESCE(p.name,'Deleted item'),m.type,m.qty,m.total,m.created_at
            FROM movements m LEFT JOIN products p ON p.id=m.product_id ORDER BY m.id DESC LIMIT 12""", null).use { c ->
            while (c.moveToNext()) out.add("${c.getString(1)} • ${c.getString(0)} • ${c.getInt(2)} units • KES ${money(c.getDouble(3))} • ${c.getString(4)}")
        }
        return out
    }
}

fun money(v: Double) = String.format(Locale.US, "%,.2f", v)

class MainActivity : Activity() {
    private var db: StockDb? = null
    private lateinit var body: LinearLayout
    private val green = 0xFF087E68.toInt()
    private val dark = 0xFF12332D.toInt()
    private val backupRequest = 4101
    private val restoreRequest = 4102

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = StockDb(this)
        showDashboard()
    }
    private fun database() = db ?: StockDb(this).also { db = it }

    private fun base(title: String) {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFFF6F8F7.toInt()) }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(20, 18, 20, 18); setBackgroundColor(dark)
        }
        header.addView(TextView(this).apply { text = "TM STOCK MANAGER"; textSize = 19f; setTextColor(-1); setTypeface(null, Typeface.BOLD) })
        header.addView(TextView(this).apply { text = title; textSize = 14f; setTextColor(0xFFD1E8E0.toInt()); setPadding(0, 5, 0, 0) })
        root.addView(header)
        val nav = LinearLayout(this).apply { setPadding(3, 4, 3, 4); setBackgroundColor(-1) }
        listOf("Home", "Stock", "Sale", "Purchase", "Reports").forEach { label ->
            nav.addView(Button(this).apply {
                text = label; textSize = 10f; isAllCaps = false; minWidth = 0; setPadding(1, 0, 1, 0)
                setOnClickListener { when(label) {
                    "Home" -> showDashboard(); "Stock" -> showStock(); "Sale" -> showMovement("SALE")
                    "Purchase" -> showMovement("PURCHASE"); else -> showReports()
                } }
            }, LinearLayout.LayoutParams(0, 48, 1f))
        }
        root.addView(nav)
        val scroll = ScrollView(this)
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(16, 16, 16, 28) }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }
    private fun heading(s: String) { body.addView(TextView(this).apply { text=s; textSize=19f; setTextColor(dark); setTypeface(null,Typeface.BOLD); setPadding(0,8,0,12) }) }
    private fun line(s: String, size: Float=14f) { body.addView(TextView(this).apply { text=s; textSize=size; setTextColor(0xFF344740.toInt()); setPadding(0,5,0,5) }) }
    private fun card(label: String, value: String) {
        val box = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(15,13,15,13); setBackgroundColor(-1) }
        box.addView(TextView(this).apply { text=label; textSize=12f; setTextColor(0xFF66766F.toInt()) })
        box.addView(TextView(this).apply { text=value; textSize=22f; setTextColor(green); setTypeface(null,Typeface.BOLD); setPadding(0,5,0,0) })
        val lp=LinearLayout.LayoutParams(-1,-2); lp.bottomMargin=9; body.addView(box,lp)
    }
    private fun action(label: String, click: () -> Unit) {
        body.addView(Button(this).apply { text=label; isAllCaps=false; setOnClickListener { click() } }, LinearLayout.LayoutParams(-1,-2))
    }
    private fun showDashboard() {
        base("Business overview")
        val t=database().totals(); val products=database().products()
        heading("Good business starts with accurate records")
        card("TOTAL PRODUCTS", products.size.toString())
        card("STOCK VALUE", "KES ${money(database().stockValue())}")
        card("TOTAL SALES", "KES ${money(t[0])}")
        card("ESTIMATED GROSS PROFIT", "KES ${money(t[2])}")
        val low=products.filter { it.qty <= it.alert }
        card("LOW / OUT OF STOCK", low.size.toString())
        heading("Quick actions")
        action("+ Add a product") { showAddProduct() }
        action("Record a sale") { showMovement("SALE") }
        action("Record a purchase") { showMovement("PURCHASE") }
        heading("Stock alerts")
        if (low.isEmpty()) line("No low-stock items.") else low.forEach { line("⚠ ${it.name}: ${it.qty} left (alert at ${it.alert})") }
        heading("Recent activity")
        val recent=database().recent()
        if(recent.isEmpty()) line("No activity recorded yet.") else recent.forEach { line(it,12f) }
    }
    private fun showStock() {
        base("Product inventory")
        heading("Current stock")
        action("+ Add new product") { showAddProduct() }
        val products=database().products()
        if(products.isEmpty()) line("No products yet. Add your first product.")
        products.forEach { p ->
            val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(14,12,14,12); setBackgroundColor(-1) }
            box.addView(TextView(this).apply { text=p.name; textSize=16f; setTextColor(dark); setTypeface(null,Typeface.BOLD) })
            box.addView(TextView(this).apply { text="SKU: ${p.sku.ifBlank { "—" }}   •   Qty: ${p.qty}\nBuy: KES ${money(p.buy)}   •   Sell: KES ${money(p.sell)}\nStock value: KES ${money(p.qty*p.buy)}"; textSize=13f; setTextColor(0xFF52635C.toInt()) })
            if(p.qty<=p.alert) box.addView(TextView(this).apply { text="LOW STOCK ALERT"; setTextColor(0xFFB54735.toInt()); textSize=12f; setTypeface(null,Typeface.BOLD) })
            val buttons=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
            buttons.addView(Button(this).apply { text="Edit"; isAllCaps=false; setOnClickListener { showEditProduct(p) } }, LinearLayout.LayoutParams(0,-2,1f))
            buttons.addView(Button(this).apply { text="Delete"; isAllCaps=false; setOnClickListener { confirmDelete(p) } }, LinearLayout.LayoutParams(0,-2,1f))
            box.addView(buttons)
            val lp=LinearLayout.LayoutParams(-1,-2); lp.bottomMargin=9; body.addView(box,lp)
        }
    }
    private fun field(hint: String): EditText = EditText(this).apply { this.hint=hint; textSize=15f; setSingleLine(true); body.addView(this, LinearLayout.LayoutParams(-1,-2)) }
    private fun showAddProduct() = showProductForm(null)
    private fun showEditProduct(p: Product) = showProductForm(p)
    private fun showProductForm(existing: Product?) {
        base(if(existing==null) "Add a product" else "Edit product")
        heading("Product details")
        val name=field("Product name (required)").apply { setText(existing?.name ?: "") }
        val sku=field("Barcode / SKU (optional)").apply { setText(existing?.sku ?: "") }
        val qty=field("Opening / current quantity").apply { inputType=2; setText(existing?.qty?.toString() ?: "") }
        val buy=field("Buying price per unit (KES)").apply { inputType=8194; setText(existing?.buy?.toString() ?: "") }
        val sell=field("Selling price per unit (KES)").apply { inputType=8194; setText(existing?.sell?.toString() ?: "") }
        val alert=field("Low-stock alert quantity (default 5)").apply { inputType=2; setText(existing?.alert?.toString() ?: "5") }
        action(if(existing==null) "SAVE PRODUCT" else "UPDATE PRODUCT") {
            val n=name.text.toString().trim(); val code=sku.text.toString().trim()
            val q=qty.text.toString().toIntOrNull() ?: 0
            val b=buy.text.toString().toDoubleOrNull() ?: 0.0
            val s=sell.text.toString().toDoubleOrNull() ?: 0.0
            val a=alert.text.toString().toIntOrNull() ?: 5
            if(n.isBlank() || q<0 || b<0 || s<0 || a<0 || !b.isFinite() || !s.isFinite()) {
                message("Enter a product name and valid non-negative numbers.")
            } else if(database().skuExists(code, existing?.id ?: -1L)) {
                message("That SKU is already assigned to another product. Use a unique SKU.")
            } else {
                val ok=if(existing==null) database().addProduct(n,code,q,b,s,a)>0 else database().updateProduct(existing.id,n,code,q,b,s,a)
                if(ok) AlertDialog.Builder(this).setMessage(if(existing==null) "Product saved successfully." else "Product updated successfully.").setPositiveButton("OK") { _,_->showStock() }.show()
                else message("The product could not be saved. Please try again.")
            }
        }
    }
    private fun confirmDelete(p: Product) {
        AlertDialog.Builder(this).setTitle("Delete ${p.name}?").setMessage("Products with recorded transactions cannot be deleted so that transaction history remains accurate.")
            .setNegativeButton("Cancel",null).setPositiveButton("Delete") { _,_->
                if(!database().canDeleteProduct(p.id)) message("This product has transaction history and cannot be deleted.")
                else { database().deleteProduct(p.id); showStock() }
            }.show()
    }
    private fun showMovement(type: String) {
        base(if(type=="SALE") "Record a sale" else "Record a purchase")
        heading(if(type=="SALE") "Sell items" else "Receive new stock")
        val products=database().products()
        if(products.isEmpty()) { line("Add products to your inventory before recording transactions."); action("Add product") { showAddProduct() }; return }
        val spinner=Spinner(this)
        spinner.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,products.map { "${it.name} • ${it.qty} in stock" })
        body.addView(spinner,LinearLayout.LayoutParams(-1,-2))
        val qty=field("Quantity").apply { inputType=2 }
        val price=field(if(type=="SALE") "Selling price per unit (KES)" else "Purchase cost per unit (KES)").apply { inputType=8194 }
        price.setText(if(type=="SALE") products.first().sell.toString() else products.first().buy.toString())
        spinner.onItemSelectedListener=object: AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) { price.setText(if(type=="SALE") products[position].sell.toString() else products[position].buy.toString()) }
        }
        action(if(type=="SALE") "SAVE SALE" else "SAVE PURCHASE") {
            val p=products.getOrNull(spinner.selectedItemPosition)
            val q=qty.text.toString().toIntOrNull() ?: 0
            val pr=price.text.toString().toDoubleOrNull() ?: -1.0
            if(p==null || q<=0 || pr<0 || !pr.isFinite()) message("Enter a valid quantity and price.")
            else if(type=="SALE" && p.qty<q) message("Not enough stock. Available quantity: ${p.qty}.")
            else if(database().movement(p.id,type,q,pr)) AlertDialog.Builder(this).setMessage("${if(type=="SALE") "Sale" else "Purchase"} recorded. Total: KES ${money(q*pr)}").setPositiveButton("OK") { _,_->showDashboard() }.show()
            else message("The transaction could not be saved. Check stock and try again.")
        }
    }
    private fun showReports() {
        base("Reports & performance")
        val t=database().totals()
        heading("All-time summary")
        card("SALES REVENUE", "KES ${money(t[0])}"); card("PURCHASE SPEND", "KES ${money(t[1])}")
        card("ESTIMATED GROSS PROFIT", "KES ${money(t[2])}"); card("NUMBER OF SALES", t[3].toInt().toString())
        card("CURRENT STOCK VALUE", "KES ${money(database().stockValue())}")
        heading("How profit is calculated")
        line("Gross profit = sales revenue minus the recorded cost of the items sold. This excludes rent, wages, transport, tax and other operating expenses.")
        heading("Data backup")
        line("Export a copy of your local database regularly. Restoring a backup replaces the current local database.")
        action("BACK UP DATABASE") { createBackup() }
        action("RESTORE DATABASE") { chooseBackup() }
        heading("Recent transactions")
        val recent=database().recent()
        if(recent.isEmpty()) line("No transactions to report yet.") else recent.forEach { line(it,12f) }
    }
    private fun createBackup() {
        val intent=Intent(Intent.ACTION_CREATE_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type="application/octet-stream"; putExtra(Intent.EXTRA_TITLE,"tm-stock-backup-${SimpleDateFormat("yyyyMMdd-HHmm",Locale.US).format(Date())}.db") }
        startActivityForResult(intent,backupRequest)
    }
    private fun chooseBackup() {
        val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type="*/*" }
        startActivityForResult(intent,restoreRequest)
    }
    @Deprecated("Use Activity Result APIs in a future update")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(resultCode!=RESULT_OK || data?.data==null) return
        val uri=data.data!!
        try {
            if(requestCode==backupRequest) {
                val source= getDatabasePath("tm_stock.db")
                contentResolver.openOutputStream(uri)?.use { output -> FileInputStream(source).use { it.copyTo(output) } } ?: throw IllegalStateException("Could not open backup destination")
                message("Database backup created successfully.")
            } else if(requestCode==restoreRequest) {
                val temp=File(cacheDir,"restore-tm-stock.db")
                contentResolver.openInputStream(uri)?.use { input -> FileOutputStream(temp).use { input.copyTo(it) } } ?: throw IllegalStateException("Could not read selected backup")
                val check=SQLiteDatabase.openDatabase(temp.absolutePath,null,SQLiteDatabase.OPEN_READONLY)
                check.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name='products'",null).use { if(!it.moveToFirst()) throw IllegalArgumentException("Selected file is not a valid TM Stock Manager backup") }
                check.close()
                db?.close(); db=null
                val target=getDatabasePath("tm_stock.db")
                target.parentFile?.mkdirs()
                temp.copyTo(target,true); temp.delete()
                database().writableDatabase
                message("Backup restored successfully.")
                showDashboard()
            }
        } catch(e: Exception) {
            message("Backup operation failed: ${e.message ?: "Unknown error"}")
        }
    }
    private fun message(text: String) { AlertDialog.Builder(this).setMessage(text).setPositiveButton("OK",null).show() }
    override fun onDestroy() { db?.close(); db=null; super.onDestroy() }
}
