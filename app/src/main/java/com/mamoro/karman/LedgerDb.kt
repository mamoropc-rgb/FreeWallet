package com.mamoro.karman

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

private fun values(vararg pairs: Pair<String, Any?>): ContentValues = ContentValues().apply {
    for ((k,v) in pairs) when(v) {
        null -> putNull(k)
        is String -> put(k,v)
        is Int -> put(k,v)
        is Long -> put(k,v)
        is Boolean -> put(k,if(v) 1 else 0)
        else -> error("Unsupported database value")
    }
}
private fun Cursor.str(k: String): String = getString(getColumnIndexOrThrow(k)) ?: ""
private fun Cursor.lng(k: String): Long = getLong(getColumnIndexOrThrow(k))
private fun Cursor.flag(k: String): Boolean = lng(k) == 1L
private fun Cursor.nullLong(k: String): Long? = getColumnIndexOrThrow(k).let { i -> if(isNull(i)) null else getLong(i) }

/** Brand-new schema: no old app database or package is accessed. */
class LedgerDb(ctx: Context): SQLiteOpenHelper(ctx.applicationContext, "karman_v1.db", null, 5) {
    override fun onConfigure(db: SQLiteDatabase) { super.onConfigure(db); db.setForeignKeyConstraintsEnabled(true) }
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE accounts(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, currency TEXT NOT NULL,
            opening_minor INTEGER NOT NULL, opening_base_minor INTEGER NOT NULL, rate_micros INTEGER NOT NULL,
            included INTEGER NOT NULL DEFAULT 1,
            bank_group TEXT NOT NULL DEFAULT '', card_last4 TEXT NOT NULL DEFAULT '')""")
        db.execSQL("""CREATE TABLE entries(id INTEGER PRIMARY KEY AUTOINCREMENT, day TEXT NOT NULL, kind TEXT NOT NULL,
            from_account INTEGER NOT NULL REFERENCES accounts(id), amount_minor INTEGER NOT NULL,
            base_minor INTEGER NOT NULL, category TEXT NOT NULL, note TEXT NOT NULL,
            to_account INTEGER REFERENCES accounts(id), to_amount_minor INTEGER, source_key TEXT UNIQUE, rate_micros INTEGER)""")
        db.execSQL("CREATE INDEX idx_entries_day ON entries(day DESC,id DESC)")
        db.execSQL("""CREATE TABLE goals(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL,
            target_minor INTEGER NOT NULL, saved_minor INTEGER NOT NULL, reserve INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE plans(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, amount_minor INTEGER NOT NULL,
            account_id INTEGER NOT NULL REFERENCES accounts(id), due TEXT NOT NULL, frequency TEXT NOT NULL,
            auto INTEGER NOT NULL, reserve INTEGER NOT NULL, anchor_day INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE budgets(id INTEGER PRIMARY KEY AUTOINCREMENT, category TEXT NOT NULL UNIQUE, limit_minor INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE templates(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, kind TEXT NOT NULL,
            category TEXT NOT NULL, account_id INTEGER NOT NULL REFERENCES accounts(id), amount_minor INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE bonds(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, nominal_minor INTEGER NOT NULL,
            quote_minor INTEGER NOT NULL, coupon_bps INTEGER NOT NULL, account_id INTEGER NOT NULL REFERENCES accounts(id))""")
        db.execSQL("""CREATE TABLE lots(id INTEGER PRIMARY KEY AUTOINCREMENT, bond_id INTEGER NOT NULL REFERENCES bonds(id),
            quantity INTEGER NOT NULL, cost_minor INTEGER NOT NULL, day TEXT NOT NULL)""")
        db.execSQL("""CREATE TABLE coupons(id INTEGER PRIMARY KEY AUTOINCREMENT, bond_id INTEGER NOT NULL REFERENCES bonds(id),
            day TEXT NOT NULL, amount_minor INTEGER NOT NULL, posted INTEGER NOT NULL DEFAULT 0,
            UNIQUE(bond_id, day))""")
        db.execSQL("CREATE TABLE preferences(key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        createCategoryTagTables(db)
        createTemplateTagTable(db)
        seedCategoryCatalog(db)
        db.insertOrThrow("accounts",null,values("name" to "Наличные", "currency" to "RUB",
            "opening_minor" to 0L, "opening_base_minor" to 0L, "rate_micros" to 1000000L, "included" to 1))
    }
    private fun createCategoryTagTables(db:SQLiteDatabase) {
        db.execSQL("""CREATE TABLE categories(id INTEGER PRIMARY KEY AUTOINCREMENT,
            name TEXT NOT NULL COLLATE NOCASE, kind TEXT NOT NULL,
            color_hex TEXT NOT NULL, icon_key TEXT NOT NULL,
            UNIQUE(kind,name))""")
        db.execSQL("""CREATE TABLE tags(id INTEGER PRIMARY KEY AUTOINCREMENT,
            name TEXT NOT NULL COLLATE NOCASE UNIQUE, color_hex TEXT NOT NULL)""")
        db.execSQL("""CREATE TABLE entry_tags(entry_id INTEGER NOT NULL REFERENCES entries(id) ON DELETE CASCADE,
            tag_id INTEGER NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
            PRIMARY KEY(entry_id,tag_id))""")
        db.execSQL("CREATE INDEX idx_entry_tags_tag ON entry_tags(tag_id)")
    }
    private fun seedCategoryCatalog(db:SQLiteDatabase) {
        val expense=listOf("Продукты" to "shopping","Транспорт" to "car","Дом" to "home",
            "Здоровье" to "health","Кафе" to "food","Покупки" to "shopping",
            "Связь" to "other","Платежи" to "work","Другое" to "other")
        val income=listOf("Зарплата" to "work","Подработка" to "work",
            "Подарки" to "gift","Возврат" to "other","Другое" to "other")
        (expense.map { Triple(Kind.EXPENSE,it.first,it.second) } +
            income.map { Triple(Kind.INCOME,it.first,it.second) }).forEach { (kind,name,icon) ->
            db.insertWithOnConflict("categories",null,values("name" to name,"kind" to kind,
                "color_hex" to "#A773FF","icon_key" to icon),SQLiteDatabase.CONFLICT_IGNORE)
        }
    }
    private fun createTemplateTagTable(db:SQLiteDatabase) {
        db.execSQL("""CREATE TABLE template_tags(
            template_id INTEGER NOT NULL REFERENCES templates(id) ON DELETE CASCADE,
            tag_id INTEGER NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
            PRIMARY KEY(template_id,tag_id))""")
        db.execSQL("CREATE INDEX idx_template_tags_tag ON template_tags(tag_id)")
    }
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        require(old in 1..4 && new==5) { "Missing migration from $old to $new" }
        if (old<2) {
            db.execSQL("ALTER TABLE accounts ADD COLUMN bank_group TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE accounts ADD COLUMN card_last4 TEXT NOT NULL DEFAULT ''")
        }
        if (old<3) {
            createCategoryTagTables(db)
            seedCategoryCatalog(db)
        }
        if (old<4) createTemplateTagTable(db)
        if (old<5) db.execSQL("ALTER TABLE entries ADD COLUMN rate_micros INTEGER")
    }
    fun snapshot(): Snapshot = mutation { snapshotRows() }
    private fun snapshotRows(): Snapshot {
        val db = readableDatabase
        fun <T> read(sql:String, transform:(Cursor)->T):List<T> {
            val list=ArrayList<T>();db.rawQuery(sql,null).use { c -> while(c.moveToNext()) list.add(transform(c)) }
            return list
        }
        val prefs = read("SELECT key,value FROM preferences") { it.str("key") to it.str("value") }.toMap()
        fun num(k:String,default:Long=0L)=prefs[k]?.toLongOrNull()?:default
        fun bool(k:String)=prefs[k]=="1"
        val settings = Settings(
            baseCurrency="RUB", displayCurrency=prefs["displayCurrency"]?.takeIf { it in listOf("RUB","EUR","USD","BYN") }?:"RUB",
            usdPerBaseMicros=num("usdPerBaseMicros",11000).coerceAtLeast(1),
            eurPerBaseMicros=num("eurPerBaseMicros",10000).coerceAtLeast(1),
            bynPerBaseMicros=num("bynPerBaseMicros",35000).coerceAtLeast(1),
            extraReserveMinor=num("extraReserveMinor"), sharedReserveMinor=num("sharedReserveMinor"),
            coveredPlansMinor=num("coveredPlansMinor"), seasonal=bool("seasonal"),
            nextIncomeDate=prefs["nextIncomeDate"]?.takeIf {
                runCatching { LocalDate.parse(it) }.isSuccess
            },
            themeMode=prefs["themeMode"]?.takeIf { it in setOf("DARK","LIGHT","SYSTEM") } ?: "DARK",
            graphicsMode=prefs["graphicsMode"]?.takeIf { it in setOf("MAX","BALANCED","FAST") } ?: "BALANCED",
            bankImportEnabled=false,
            bankImportAccountId=0L
        )
        val tagAssignments = read("""SELECT et.entry_id AS eid,t.name AS tag_name
            FROM entry_tags et JOIN tags t ON t.id=et.tag_id ORDER BY et.entry_id,t.name""") {
            it.lng("eid") to it.str("tag_name")
        }.groupBy({it.first},{it.second})
        val templateTags = read("SELECT template_id,tag_id FROM template_tags ORDER BY template_id,tag_id") {
            it.lng("template_id") to it.lng("tag_id")
        }.groupBy({it.first},{it.second})
        return Snapshot(
            accounts=read("SELECT * FROM accounts ORDER BY id") { Account(it.lng("id"),it.str("name"),it.str("currency"),
                it.lng("opening_minor"),it.lng("opening_base_minor"),it.lng("rate_micros"),it.flag("included"),
                it.str("bank_group"),it.str("card_last4")) },
            entries=read("SELECT * FROM entries ORDER BY day DESC,id DESC") { Entry(it.lng("id"),it.str("day"),it.str("kind"),
                it.lng("from_account"),it.lng("amount_minor"),it.lng("base_minor"),it.str("category"),
                it.str("note"),it.nullLong("to_account"),it.nullLong("to_amount_minor"),
                it.getString(it.getColumnIndexOrThrow("source_key")),
                tagAssignments[it.lng("id")].orEmpty(),it.nullLong("rate_micros")) },
            goals=read("SELECT * FROM goals ORDER BY id") { Goal(it.lng("id"),it.str("title"),it.lng("target_minor"),it.lng("saved_minor"),it.flag("reserve")) },
            plans=read("SELECT * FROM plans ORDER BY due,id") { Plan(it.lng("id"),it.str("title"),it.lng("amount_minor"),
                it.lng("account_id"),it.str("due"),it.str("frequency"),it.flag("auto"),it.flag("reserve"),it.lng("anchor_day").toInt()) },
            budgets=read("SELECT * FROM budgets ORDER BY category") { Budget(it.lng("id"),it.str("category"),it.lng("limit_minor")) },
            templates=read("SELECT * FROM templates ORDER BY id DESC") { Template(it.lng("id"),it.str("title"),it.str("kind"),
                it.str("category"),it.lng("account_id"),it.lng("amount_minor"),templateTags[it.lng("id")].orEmpty()) },
            bonds=read("SELECT * FROM bonds ORDER BY id DESC") { Bond(it.lng("id"),it.str("name"),it.lng("nominal_minor"),
                it.lng("quote_minor"),it.lng("coupon_bps").toInt(),it.lng("account_id")) },
            lots=read("SELECT * FROM lots ORDER BY day,id") { Lot(it.lng("id"),it.lng("bond_id"),it.lng("quantity"),it.lng("cost_minor"),it.str("day")) },
            coupons=read("SELECT * FROM coupons ORDER BY day,id") { Coupon(it.lng("id"),it.lng("bond_id"),it.str("day"),it.lng("amount_minor"),it.flag("posted")) },
            settings=settings,
            categories=read("SELECT * FROM categories ORDER BY kind,name") {
                WalletCategory(it.lng("id"),it.str("name"),it.str("kind"),
                    it.str("color_hex"),it.str("icon_key")) },
            tags=read("SELECT * FROM tags ORDER BY name") {
                WalletTag(it.lng("id"),it.str("name"),it.str("color_hex")) }
        )
    }
    private inline fun <T> mutation(block:(SQLiteDatabase)->T):T {
        val db=writableDatabase
        db.beginTransaction()
        try { val value=block(db);db.setTransactionSuccessful();return value }
        finally { db.endTransaction() }
    }
    private fun insertEntry(db:SQLiteDatabase, kind:String, accountId:Long, local:Long, base:Long,
        category:String, note:String, day:String, destination:Long?=null, credited:Long?=null, source:String?=null, rate:Long?=null):Long {
        require(local in 1..Money.MAX_MINOR && base in 0..Money.MAX_MINOR)
        require(category.length<=80 && note.length<=500)
        LocalDate.parse(day)
        return db.insertOrThrow("entries",null,values("day" to day,"kind" to kind,"from_account" to accountId,
            "amount_minor" to local,"base_minor" to base,"category" to category,"note" to note,
            "to_account" to destination,"to_amount_minor" to credited,"source_key" to source,"rate_micros" to rate))
    }
    fun account(name:String,currency:String,opening:Long,bankGroup:String="",cardLast4:String=""):Long=mutation { db ->
        require(name.isNotBlank()&&name.length<=80&&currency in listOf("RUB","USD","EUR","BYN"))
        require(opening in 0..Money.MAX_MINOR)
        val current=snapshot()
        val bank=BankSubaccounts.cleanBank(bankGroup)
        BankSubaccounts.verifyMetadata(current.accounts,bank,cardLast4)
        val rate = FxRates.basePerNativeMicros(current.settings, currency)
        db.insertOrThrow("accounts",null,values("name" to name,"currency" to currency,"opening_minor" to opening,
            "opening_base_minor" to Money.toBase(opening,rate),"rate_micros" to rate,"included" to 1,
            "bank_group" to bank,"card_last4" to cardLast4))
    }
    fun includeAccount(id:Long,include:Boolean)=mutation { db ->
        require(db.update("accounts",values("included" to include),"id=?",arrayOf(id.toString()))==1)
    }
    fun editAccount(id:Long,name:String,currency:String,opening:Long,bankGroup:String="",cardLast4:String="") = mutation { db ->
        val s=snapshot()
        val old=s.accounts.firstOrNull { it.id==id } ?: error("Счёт не найден")
        require(name.isNotBlank() && name.length<=80 && currency in listOf("RUB","USD","EUR","BYN"))
        require(opening in 0..Money.MAX_MINOR)
        val bank=BankSubaccounts.cleanBank(bankGroup)
        BankSubaccounts.verifyMetadata(s.accounts,bank,cardLast4,id)
        if (AccountRules.hasLinkedData(s,id)) {
            require(currency==old.currency && opening==old.openingMinor) {
                "Счёт связан с операциями, планами или инвестициями: нельзя менять валюту и начальный остаток"
            }
        }
        val rate=if (currency==old.currency && opening==old.openingMinor) old.rateMicros
                 else FxRates.basePerNativeMicros(s.settings,currency)
        require(db.update("accounts",values("name" to name,"currency" to currency,
            "opening_minor" to opening,"opening_base_minor" to
                if (currency==old.currency && opening==old.openingMinor) old.openingBaseMinor else Money.toBase(opening,rate),
            "rate_micros" to rate,"bank_group" to bank,"card_last4" to cardLast4),
            "id=?",arrayOf(id.toString()))==1)
    }
    fun deleteAccount(id:Long) = mutation { db ->
        val s=snapshot()
        require(AccountRules.canDelete(s,id)) {
            "Нельзя удалить последний счёт или счёт с операциями, планами, шаблонами или инвестициями"
        }
        require(db.delete("accounts","id=?",arrayOf(id.toString()))==1) { "Счёт не найден" }
    }
    fun saveCategory(id:Long?,name:String,kind:String,colorHex:String,iconKey:String):Long=mutation { db ->
        val clean=CategoryTagRules.name(name)
        val type=CategoryTagRules.categoryKind(kind)
        val color=CategoryTagRules.color(colorHex)
        val icon=CategoryTagRules.icon(iconKey)
        if(id==null) {
            db.insertOrThrow("categories",null,values("name" to clean,"kind" to type,
                "color_hex" to color,"icon_key" to icon))
        } else {
            val previous=snapshot().categories.firstOrNull { it.id==id } ?: error("Категория не найдена")
            require(previous.kind==type) {"Для уже созданной категории нельзя менять тип доход/расход"}
            require(db.update("categories",values("name" to clean,"color_hex" to color,
                "icon_key" to icon),"id=?",arrayOf(id.toString()))==1)
            if(previous.name!=clean) {
                // A rename keeps history, templates and category-based budget sums aligned.
                db.update("entries",values("category" to clean),"kind=? AND category=?",
                    arrayOf(type,previous.name))
                if(type==Kind.EXPENSE) db.update("budgets",values("category" to clean),
                    "category=?",arrayOf(previous.name))
                db.update("templates",values("category" to clean),"kind=? AND category=?",
                    arrayOf(type,previous.name))
            }
            id
        }
    }
    fun deleteCategory(id:Long)=mutation { db ->
        // Historic operations keep their category labels and remain in analytics.
        require(db.delete("categories","id=?",arrayOf(id.toString()))==1) {"Категория не найдена"}
    }
    fun saveTag(id:Long?,name:String,colorHex:String):Long=mutation { db ->
        val clean=CategoryTagRules.name(name)
        val color=CategoryTagRules.color(colorHex)
        if(id==null) db.insertOrThrow("tags",null,values("name" to clean,"color_hex" to color))
        else {
            require(db.update("tags",values("name" to clean,"color_hex" to color),
                "id=?",arrayOf(id.toString()))==1) {"Тег не найден"}
            id
        }
    }
    fun deleteTag(id:Long)=mutation { db ->
        // ON DELETE CASCADE removes only the tag associations, not transactions.
        require(db.delete("tags","id=?",arrayOf(id.toString()))==1) {"Тег не найден"}
    }
    private fun assignTags(db:SQLiteDatabase,entryId:Long,ids:List<Long>) {
        val unique=CategoryTagRules.tagIds(ids)
        require(db.rawQuery("SELECT 1 FROM entries WHERE id=?",arrayOf(entryId.toString()))
            .use {it.moveToFirst()}) {"Операция не найдена"}
        if(unique.isNotEmpty()) {
            val available=mutableSetOf<Long>()
            db.rawQuery("SELECT id FROM tags",null).use { c -> while(c.moveToNext()) available.add(c.getLong(0)) }
            require(unique.all { it in available }) {"Некоторые теги не найдены"}
        }
        db.delete("entry_tags","entry_id=?",arrayOf(entryId.toString()))
        unique.forEach { tagId -> db.insertOrThrow("entry_tags",null,
            values("entry_id" to entryId,"tag_id" to tagId)) }
    }
    fun setEntryTags(entryId:Long,ids:List<Long>)=mutation { db -> assignTags(db,entryId,ids) }

    private fun assignTemplateTags(db:SQLiteDatabase,templateId:Long,ids:List<Long>) {
        val unique=CategoryTagRules.tagIds(ids)
        require(db.rawQuery("SELECT 1 FROM templates WHERE id=?",arrayOf(templateId.toString()))
            .use {it.moveToFirst()}) {"Шаблон не найден"}
        val available=mutableSetOf<Long>()
        db.rawQuery("SELECT id FROM tags",null).use {c->while(c.moveToNext()) available.add(c.getLong(0))}
        require(unique.all {it in available}) {"Некоторые теги не найдены"}
        db.delete("template_tags","template_id=?",arrayOf(templateId.toString()))
        unique.forEach {tagId->db.insertOrThrow("template_tags",null,
            values("template_id" to templateId,"tag_id" to tagId))}
    }
    fun setTemplateTags(templateId:Long,ids:List<Long>)=mutation {db->assignTemplateTags(db,templateId,ids)}

    fun entry(kind:String,accountId:Long,amount:Long,category:String,note:String="",
        date:LocalDate=LocalDate.now(),toId:Long?=null,toAmount:Long?=null,
        tagIds:List<Long> = emptyList(),templateId:Long?=null):Long=mutation { db ->
        require(kind in listOf(Kind.INCOME,Kind.EXPENSE,Kind.TRANSFER))
        val current=snapshot()
        val accounts=current.accounts
        val a=accounts.first { it.id==accountId }
        val currentSettings=current.settings
        val rate=FxRates.basePerNativeMicros(currentSettings,a.currency)
        val base=Money.toBase(amount,rate)
        val entryId=if(kind==Kind.TRANSFER) {
            require(tagIds.isEmpty()) {"Теги назначаются только доходам и расходам"}
            val dest=accounts.first{it.id==toId};require(dest.id!=accountId)
            require(a.currency!=dest.currency || toAmount==null || toAmount==amount) { "Для одной валюты суммы перевода должны совпадать" }
            val credit=if(a.currency==dest.currency) amount else toAmount?:FxRates.fromBase(currentSettings,dest.currency,base)
            require(credit in 1..Money.MAX_MINOR)
            insertEntry(db,kind,accountId,amount,base,"Перевод",note,date.toString(),toId,credit,rate=rate)
        } else insertEntry(db,kind,accountId,amount,base,category,note,date.toString(),rate=rate)
        if(tagIds.isNotEmpty()) assignTags(db,entryId,tagIds)
        // Remember the chosen tags for the next use in the same transaction as this entry.
        if(templateId!=null) {
            require(kind!=Kind.TRANSFER) {"Шаблон поддерживает доходы и расходы"}
            assignTemplateTags(db,templateId,tagIds)
        }
        entryId
    }
    fun editEntryDetails(id:Long,category:String,note:String,day:LocalDate,tagIds:List<Long>?=null) {
        val old=snapshot().entries.first { it.id==id }
        editEntry(id,old.amountMinor,old.toAmountMinor,category,note,day,tagIds,old)
    }
    fun editEntry(id:Long,amount:Long,credited:Long?,category:String,note:String,day:LocalDate,
                  tagIds:List<Long>?=null,expected:Entry?=null)=mutation { db ->
        val state=snapshot();val old=state.entries.firstOrNull {it.id==id} ?: error("Операция удалена")
        require(expected==null || old==expected) { "Операция изменилась. Откройте её заново" }
        require(old.kind in setOf(Kind.EXPENSE,Kind.INCOME,Kind.TRANSFER,Kind.ADJUSTMENT)) {"Архивную системную операцию изменять нельзя"}
        require(note.length<=500 && category.isNotBlank() && category.length<=80) {"Проверьте категорию и комментарий (до 500 символов)"}
        require(if(old.kind==Kind.ADJUSTMENT) amount!=0L && amount in -Money.MAX_MINOR..Money.MAX_MINOR else amount in 1..Money.MAX_MINOR) {"Введите корректную сумму"}
        val account=state.accounts.first {it.id==old.fromAccount}
        val base=when {
            amount==old.amountMinor -> old.baseMinor
            account.currency=="RUB" -> amount
            old.rateMicros!=null -> Money.toBase(amount,old.rateMicros)
            else -> java.math.BigDecimal.valueOf(old.baseMinor).multiply(java.math.BigDecimal.valueOf(amount))
                .divide(java.math.BigDecimal.valueOf(old.amountMinor),0,java.math.RoundingMode.HALF_UP).longValueExact()
        }
        require(base in -Money.MAX_MINOR..Money.MAX_MINOR) {"Сумма слишком велика"}
        val toAmount=if(old.kind==Kind.TRANSFER) {
            val dest=state.accounts.first {it.id==old.toAccount}
            if(dest.currency==account.currency) amount else (credited ?: error("Введите сумму зачисления"))
                .also {require(it in 1..Money.MAX_MINOR)}
        } else null
        check(db.update("entries",values("amount_minor" to amount,"base_minor" to base,
            "to_amount_minor" to toAmount,"category" to if(old.kind==Kind.TRANSFER) "Перевод" else if(old.kind==Kind.ADJUSTMENT) "Корректировка баланса" else category,
            "note" to note,"day" to day.toString()),"id=?",arrayOf(id.toString()))==1)
        if(tagIds!=null && old.kind in setOf(Kind.EXPENSE,Kind.INCOME)) assignTags(db,id,tagIds)
    }
    fun correctBalance(accountId:Long,target:Long,note:String="",day:LocalDate=LocalDate.now(),expected:Long?=null):Long=mutation {db->
        require(target in -Money.MAX_MINOR..Money.MAX_MINOR && note.length<=500) {"Проверьте баланс и комментарий"}
        val s=snapshot();val a=s.accounts.firstOrNull {it.id==accountId} ?: error("Счёт удалён")
        val current=LedgerMath.accountLocal(a,s.entries)
        require(expected==null || expected==current) {"Баланс изменился. Откройте корректировку заново"}
        val delta=Math.subtractExact(target,current)
        require(delta!=0L) {"Баланс уже равен указанной сумме"}
        require(delta in -Money.MAX_MINOR..Money.MAX_MINOR) {"Размер корректировки слишком велик"}
        val rate=FxRates.basePerNativeMicros(s.settings,a.currency);val base=Money.toBase(delta,rate)
        require(base in -Money.MAX_MINOR..Money.MAX_MINOR) {"Размер корректировки слишком велик"}
        db.insertOrThrow("entries",null,values("day" to day.toString(),"kind" to Kind.ADJUSTMENT,
            "from_account" to accountId,"amount_minor" to delta,"base_minor" to base,
            "category" to "Корректировка баланса","note" to note,"rate_micros" to rate))
    }
    fun deleteEntry(id:Long)=mutation { db ->
        val e=snapshot().entries.first {it.id==id}
        require(e.kind in listOf(Kind.INCOME,Kind.EXPENSE,Kind.TRANSFER,Kind.ADJUSTMENT)) { "Архивную системную запись удалять нельзя" }
        db.delete("entries","id=?",arrayOf(id.toString()))
    }
    fun goal(title:String,target:Long,reserve:Boolean)=mutation { db ->
        require(title.isNotBlank() && title.length<=500 && target in 1..Money.MAX_MINOR)
        db.insertOrThrow("goals",null,values("title" to title,"target_minor" to target,"saved_minor" to 0L,"reserve" to reserve))
    }
    fun saved(goalId:Long,value:Long)=mutation { db ->
        require(value in 0..Money.MAX_MINOR)
        require(db.update("goals",values("saved_minor" to value),"id=?",arrayOf(goalId.toString()))==1)
    }
    fun plan(title:String,amount:Long,accountId:Long,due:LocalDate,frequency:String,auto:Boolean,reserve:Boolean):Long=
        savePlan(null,title,amount,accountId,due,frequency,auto,reserve)
    fun savePlan(id:Long?,title:String,amount:Long,accountId:Long,due:LocalDate,frequency:String,auto:Boolean,reserve:Boolean,expectedDue:String?=null):Long=mutation {db->
        require(title.isNotBlank() && title.length<=500 && amount in 1..Money.MAX_MINOR && frequency in listOf("ONCE","MONTHLY","WEEKLY")) {"Проверьте название, сумму и периодичность"}
        val state=snapshot();require(state.accounts.any {it.id==accountId}) {"Выберите счёт"}
        val old=id?.let {key->state.plans.firstOrNull {it.id==key} ?: error("Платёж удалён")}
        require(expectedDue==null || old?.due==expectedDue) {"Платёж уже обработан. Откройте его заново"}
        val cv=values("title" to title.trim(),"amount_minor" to amount,"account_id" to accountId,
            "due" to due.toString(),"frequency" to frequency,"auto" to auto,"reserve" to reserve,
            "anchor_day" to if(old!=null && old.due==due.toString()) old.anchorDay else due.dayOfMonth)
        if(id==null) db.insertOrThrow("plans",null,cv) else {check(db.update("plans",cv,"id=?",arrayOf(id.toString()))==1);id}
    }
    fun deletePlan(id:Long)=mutation {db->check(db.delete("plans","id=?",arrayOf(id.toString()))==1)}
    fun editGoal(id:Long,title:String,target:Long,saved:Long,reserve:Boolean)=mutation {db->
        require(title.isNotBlank() && title.length<=500 && target in 1..Money.MAX_MINOR && saved in 0..Money.MAX_MINOR) {"Проверьте название и суммы цели"}
        check(db.update("goals",values("title" to title.trim(),"target_minor" to target,"saved_minor" to saved,"reserve" to reserve),"id=?",arrayOf(id.toString()))==1)
    }
    fun deleteGoal(id:Long)=mutation {db->check(db.delete("goals","id=?",arrayOf(id.toString()))==1)}
    fun deleteBudget(id:Long)=mutation {db->check(db.delete("budgets","id=?",arrayOf(id.toString()))==1)}
    fun editTemplate(id:Long,title:String,kind:String,category:String,accountId:Long,amount:Long,tagIds:List<Long>)=mutation {db->
        require(title.isNotBlank() && title.length<=500 && category.isNotBlank() && category.length<=80 && kind in listOf(Kind.EXPENSE,Kind.INCOME) && amount in 0..Money.MAX_MINOR)
        check(db.update("templates",values("title" to title.trim(),"kind" to kind,"category" to category,"account_id" to accountId,"amount_minor" to amount),"id=?",arrayOf(id.toString()))==1)
        assignTemplateTags(db,id,tagIds)
    }
    fun postPlan(id:Long,today:LocalDate=LocalDate.now()):Boolean=mutation { db ->
        val current=snapshot()
        val plan=current.plans.first{it.id==id}
        val due=LocalDate.parse(plan.due)
        require(!due.isAfter(today))
        val account=current.accounts.first { it.id==plan.accountId }
        val key="plan:$id:$due"
        if(db.rawQuery("SELECT 1 FROM entries WHERE source_key=?",arrayOf(key)).use{it.moveToFirst()}) false
        else {
            insertEntry(db,Kind.EXPENSE,plan.accountId,plan.amountMinor,FxRates.toBase(current.settings,account.currency,plan.amountMinor),
                "Платежи",plan.title.take(500),due.toString(),source=key,rate=FxRates.basePerNativeMicros(current.settings,account.currency))
            if(plan.frequency=="ONCE") db.update("plans",values("auto" to false,"reserve" to false),"id=?",arrayOf(id.toString()))
            else db.update("plans",values("due" to LedgerMath.nextDate(due,plan.frequency,plan.anchorDay).toString()),"id=?",arrayOf(id.toString()))
            true
        }
    }
    fun processAutoPlans(today:LocalDate=LocalDate.now()) {
        // Invoked on app start; per-occurrence source_key prevents duplicate debits.
        var count=0
        while(count++<120) {
            val next=snapshot().plans.firstOrNull { it.auto && !LocalDate.parse(it.due).isAfter(today) } ?:break
            postPlan(next.id,today)
        }
    }
    fun budget(category:String,limitMinor:Long)=mutation { db ->
        require(category.isNotBlank() && category.length<=80 && limitMinor in 1..Money.MAX_MINOR)
        db.insertWithOnConflict("budgets",null,values("category" to category,"limit_minor" to limitMinor),SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun template(title:String,kind:String,category:String,accountId:Long,amount:Long,
        tagIds:List<Long> = emptyList()):Long=mutation { db ->
        require(title.isNotBlank()&&title.length<=500&&category.isNotBlank()&&category.length<=80&&kind in listOf(Kind.EXPENSE,Kind.INCOME)&&amount in 0..Money.MAX_MINOR)
        val id=db.insertOrThrow("templates",null,values("title" to title,"kind" to kind,"category" to category,
            "account_id" to accountId,"amount_minor" to amount))
        assignTemplateTags(db,id,tagIds)
        id
    }
    fun entryWithTemplate(kind:String,accountId:Long,amount:Long,category:String,note:String,date:LocalDate,
        tagIds:List<Long>,templateId:Long?,newTemplateTitle:String?,templateAmount:Long)=mutation {_ ->
        entry(kind,accountId,amount,category,note,date,tagIds=tagIds,templateId=templateId)
        if(newTemplateTitle!=null) template(newTemplateTitle,kind,category,accountId,templateAmount,tagIds)
        Unit
    }
    fun deleteTemplate(id:Long)=mutation { db ->
        require(db.delete("templates","id=?",arrayOf(id.toString()))==1) { "Шаблон не найден" }
    }
    private fun validatePreference(key:String,value:String) {
        require(value.length<=50) {"Слишком длинное значение настройки"}
        when(key) {
            "extraReserveMinor","sharedReserveMinor","coveredPlansMinor" -> require(value.toLongOrNull() in 0L..Money.MAX_MINOR) {"Резерв должен быть неотрицательной суммой"}
            "usdPerBaseMicros","eurPerBaseMicros","bynPerBaseMicros" -> require(value.toLongOrNull() in 10L..1_000_000_000_000L) {"Некорректный курс"}
            "themeMode" -> require(value in setOf("DARK","LIGHT","SYSTEM"))
            "graphicsMode" -> require(value in setOf("MAX","BALANCED","FAST"))
            "displayCurrency" -> require(value in setOf("RUB","EUR","USD","BYN"))
            "seasonal","bankImportEnabled" -> require(value in setOf("0","1"))
            "nextIncomeDate" -> LocalDate.parse(value)
        }
    }
    fun setPreference(key:String,value:String)=mutation { db ->
        require(key in setOf("displayCurrency","usdPerBaseMicros","eurPerBaseMicros","bynPerBaseMicros",
            "extraReserveMinor","sharedReserveMinor","coveredPlansMinor","seasonal","nextIncomeDate","themeMode","graphicsMode", "bankImportEnabled", "bankImportAccountId"))
        validatePreference(key,value)
        if (key=="nextIncomeDate") LocalDate.parse(value)
        if (key=="bankImportEnabled") require(value == "0" || value == "1")
        if (key=="bankImportAccountId") {
            val id=value.toLongOrNull() ?: error("Некорректный идентификатор счёта")
            require(snapshot().accounts.any { it.id==id && it.currency=="RUB" }) {
                "Для автоматических покупок выберите рублёвый счёт"
            }
        }
        if (key=="themeMode") require(value in setOf("DARK","LIGHT","SYSTEM"))
        if (key=="graphicsMode") require(value in setOf("MAX","BALANCED","FAST"))
        if (key in setOf("usdPerBaseMicros","eurPerBaseMicros","bynPerBaseMicros")) {
            val normalized=value.toLongOrNull() ?: error("Некорректный курс")
            require(normalized in 10L..1_000_000_000_000L) { "Некорректный курс" }
        }
        db.insertWithOnConflict("preferences",null,values("key" to key,"value" to value),SQLiteDatabase.CONFLICT_REPLACE)
    }
    private fun validateImportedData(s:Snapshot) {
        require(s.accounts.isNotEmpty() && s.accounts.size<100000)
        require(s.accounts.all { a ->
            a.name.isNotBlank() && a.name.length<=80 && a.currency in listOf("RUB","USD","EUR","BYN") &&
                a.openingMinor in 0..Money.MAX_MINOR && a.openingBaseMinor>=0L &&
                a.rateMicros in 1..100000000000L && (a.currency!="RUB"||a.rateMicros==1000000L) &&
                a.bankGroup.length<=60 && (a.cardLast4.isEmpty() || a.cardLast4.matches(Regex("[0-9]{4}"))) &&
                (a.cardLast4.isEmpty() || a.bankGroup.isNotBlank())
        })
        s.accounts.forEach { a ->
            BankSubaccounts.verifyMetadata(s.accounts.filter { it.id != a.id },a.bankGroup,a.cardLast4,a.id)
        }
        require((s.accounts.map{it.id}+s.entries.map{it.id}+s.goals.map{it.id}+s.plans.map{it.id}+s.templates.map{it.id}+s.budgets.map{it.id}+s.categories.map{it.id}+s.tags.map{it.id}).all{it>0}) {"Некорректный идентификатор"}
        val accIds=s.accounts.map{it.id}.toSet()
        require(s.entries.all { e ->
            e.fromAccount in accIds && e.toAccount?.let{it in accIds}!=false &&
                e.kind in listOf(Kind.INCOME,Kind.EXPENSE,Kind.TRANSFER,Kind.ADJUSTMENT,Kind.BUY,Kind.SELL,Kind.COUPON) &&
                (if(e.kind==Kind.ADJUSTMENT) e.amountMinor!=0L && e.amountMinor in -Money.MAX_MINOR..Money.MAX_MINOR && e.baseMinor in -Money.MAX_MINOR..Money.MAX_MINOR && (e.baseMinor==0L || (e.baseMinor>0)==(e.amountMinor>0)) else e.amountMinor in 1..Money.MAX_MINOR && e.baseMinor in 0..Money.MAX_MINOR) &&
                (e.rateMicros==null || e.rateMicros in 1L..100000000000L) &&
                e.category.length<=80 && e.note.length<=500 &&
                runCatching{LocalDate.parse(e.day)}.isSuccess &&
                (e.kind!=Kind.TRANSFER||(e.toAccount!=null&&e.toAccount!=e.fromAccount&&e.toAmountMinor in 1..Money.MAX_MINOR)) &&
                (e.kind==Kind.TRANSFER || (e.toAccount==null && e.toAmountMinor==null))
        })
        require(s.plans.all {it.amountMinor in 1..Money.MAX_MINOR && it.accountId in accIds &&
            it.frequency in listOf("ONCE","MONTHLY","WEEKLY") && it.anchorDay in 1..31 &&
            runCatching{LocalDate.parse(it.due)}.isSuccess})
        require(s.goals.all {it.targetMinor in 1..Money.MAX_MINOR && it.savedMinor in 0..Money.MAX_MINOR})
        require(s.budgets.all{it.monthlyLimitMinor in 1..Money.MAX_MINOR})
        val bondIds=s.bonds.map{it.id}.toSet()
        require(s.bonds.all{it.accountId in accIds && it.nominalMinor in 1..Money.MAX_MINOR &&
            it.quoteMinor in 0..Money.MAX_MINOR && it.couponBps in 0..100000})
        require(s.lots.all{it.bondId in bondIds && it.quantity in 1..100000000 &&
            it.costMinor in 1..Money.MAX_MINOR && runCatching{LocalDate.parse(it.day)}.isSuccess})
        require(s.coupons.all{it.bondId in bondIds && it.amountMinor in 1..Money.MAX_MINOR &&
            runCatching{LocalDate.parse(it.day)}.isSuccess})
        require(s.templates.all{it.accountId in accIds&&it.kind in listOf(Kind.EXPENSE,Kind.INCOME)&&
            it.amountMinor in 0..Money.MAX_MINOR && it.tagIds.size<=12 &&
            it.tagIds.all {tagId->s.tags.any {tag->tag.id==tagId}}})
        require(s.categories.all { it.name.isNotBlank() && it.kind in listOf(Kind.EXPENSE,Kind.INCOME) &&
            runCatching { CategoryTagRules.color(it.colorHex) }.isSuccess &&
                runCatching { CategoryTagRules.icon(it.iconKey) }.isSuccess })
        require(s.tags.all { it.name.isNotBlank() && runCatching {CategoryTagRules.color(it.colorHex)}.isSuccess })
        require(s.entries.all { it.tags.size<=12 && it.tags.all { tag -> s.tags.any { def->def.name==tag } } })
        s.accounts.forEach{LedgerMath.accountBase(it,s.entries);LedgerMath.accountLocal(it,s.entries)}
        s.bonds.forEach{LedgerMath.bondMarketValue(s,it)}
        LedgerMath.cashBase(s)
    }
    private val backupTables=listOf("accounts","entries","goals","plans","budgets","templates","bonds","lots","coupons","preferences","categories","tags","entry_tags","template_tags")
    /** Irreversible user-requested reset, performed in one SQLite transaction.
     * Retain the schema (including archive-only legacy tables) for backup compatibility.
     * Remove preferences so bank notification importing is disabled immediately.
     */
    fun resetWallet(): Unit = mutation { db ->
        backupTables.asReversed().forEach { db.delete(it,null,null) }
        seedCategoryCatalog(db)
        db.insertOrThrow("accounts",null,values(
            "name" to "Наличные", "currency" to "RUB",
            "opening_minor" to 0L, "opening_base_minor" to 0L,
            "rate_micros" to 1000000L, "included" to 1
        ))
        Unit
    }
    fun exportJson():String = mutation { db ->
        val result=JSONObject().put("format","karman-v1").put("schema",2)
        backupTables.forEach { table ->
            val rows=JSONArray()
            db.query(table,null,null,null,null,null,null).use { c ->
                while(c.moveToNext()) {
                    val row=JSONObject()
                    for(i in 0 until c.columnCount) {
                        if(c.isNull(i)) row.put(c.getColumnName(i),JSONObject.NULL)
                        else when(c.getType(i)) {
                            Cursor.FIELD_TYPE_INTEGER-> row.put(c.getColumnName(i),c.getLong(i))
                            Cursor.FIELD_TYPE_STRING->row.put(c.getColumnName(i),c.getString(i))
                            else ->error("Unexpected column type in $table")
                        }
                    }
                    rows.put(row)
                }
            }
            result.put(table,rows)
        }
        result.toString(2)
    }
    fun importJson(json:String) {
        require(json.length<=30_000_000) { "Файл слишком велик" }
        val root=JSONObject(json);require(root.optString("format")=="karman-v1"&&root.get("schema") in listOf(1,2))
        val allowedColumns=mapOf(
            "accounts" to setOf("id","name","currency","opening_minor","opening_base_minor","rate_micros","included","bank_group","card_last4"),
            "entries" to setOf("id","day","kind","from_account","amount_minor","base_minor","category","note","to_account","to_amount_minor","source_key","rate_micros"),
            "goals" to setOf("id","title","target_minor","saved_minor","reserve"),
            "plans" to setOf("id","title","amount_minor","account_id","due","frequency","auto","reserve","anchor_day"),
            "budgets" to setOf("id","category","limit_minor"),
            "templates" to setOf("id","title","kind","category","account_id","amount_minor"),
            "bonds" to setOf("id","name","nominal_minor","quote_minor","coupon_bps","account_id"),
            "lots" to setOf("id","bond_id","quantity","cost_minor","day"),
            "coupons" to setOf("id","bond_id","day","amount_minor","posted"),
            "preferences" to setOf("key","value"),
            "categories" to setOf("id","name","kind","color_hex","icon_key"),
            "tags" to setOf("id","name","color_hex"),
            "entry_tags" to setOf("entry_id","tag_id"),
            "template_tags" to setOf("template_id","tag_id")
        )
        val textColumns=setOf("name","currency","bank_group","card_last4","day","kind","category","note",
            "source_key","title","due","frequency","key","value","color_hex","icon_key")
        val optionalTables=setOf("categories","tags","entry_tags","template_tags")
        backupTables.forEach { name ->
            require((root.has(name) || name in optionalTables) &&
                (!root.has(name) || root.getJSONArray(name).length()<=100000))
        }
        mutation { db ->
            backupTables.asReversed().forEach { db.delete(it,null,null) }
            for(name in backupTables) {
                if(!root.has(name)) continue // Backward-compatible 1.0.6 backup
                val a=root.getJSONArray(name)
                for(i in 0 until a.length()) {
                    val o=a.getJSONObject(i); val cv=ContentValues()
                    if("id" in allowedColumns.getValue(name)) {
                        val identity=o.opt("id")
                        require((identity is Int || identity is Long) && (identity as Number).toLong()>0) {
                            "В копии отсутствует корректный идентификатор: $name"
                        }
                    }
                    val keys=o.keys()
                    while(keys.hasNext()) {
                        val key=keys.next();require(key in allowedColumns.getValue(name))
                        val v=o.get(key)
                        when(v) {
                            JSONObject.NULL -> cv.putNull(key)
                            is String -> {require(key in textColumns){"Ожидалось целое число: $name.$key"};cv.put(key,v)}
                            is Int ->{require(key !in textColumns){"Ожидался текст: $name.$key"};cv.put(key,v)}
                            is Long ->{require(key !in textColumns){"Ожидался текст: $name.$key"};cv.put(key,v)}
                            is Number ->error("В копии указано дробное значение в целочисленном поле: $name.$key")
                            else ->error("Некорректное значение резервной копии")
                        }
                    }
                    db.insertOrThrow(name,null,cv)
                }
            }
            if(!root.has("categories")) seedCategoryCatalog(db)
            db.rawQuery("SELECT key,value FROM preferences",null).use {c->while(c.moveToNext()) validatePreference(c.getString(0),c.getString(1))}
            listOf("accounts" to "included","goals" to "reserve","plans" to "auto","plans" to "reserve","coupons" to "posted").forEach {(table,column)->
                require(db.rawQuery("SELECT 1 FROM $table WHERE $column NOT IN (0,1)",null).use {!it.moveToFirst()}) {"Некорректный флаг в $table"}
            }
            validateImportedData(snapshot())
        }
    }
}
