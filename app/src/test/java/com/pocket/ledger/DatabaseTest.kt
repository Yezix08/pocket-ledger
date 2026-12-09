package com.pocket.ledger

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.pocket.ledger.data.LedgerRepository
import com.pocket.ledger.data.db.AppDatabase
import com.pocket.ledger.data.db.SeedCallback
import com.pocket.ledger.data.db.TransactionEntity
import com.pocket.ledger.data.model.TxSource
import com.pocket.ledger.data.model.TxStatus
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.util.Dates
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 在 JVM 上用 Robolectric 真跑 Room：建库、种子数据、聚合 SQL、预算、去重、多账本隔离。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository

    private val now = System.currentTimeMillis()
    private val bookId = 1L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(SeedCallback())
            .allowMainThreadQueries()
            .build()
        repo = LedgerRepository(db.transactionDao(), db.categoryDao(), db.budgetDao(), db.bookDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `首次建库写入默认分类和默认账本`() = runBlocking {
        val expenses = repo.categoriesOf(TxType.EXPENSE).map { it.name }
        val incomes = repo.categoriesOf(TxType.INCOME).map { it.name }
        assertEquals(listOf("餐饮", "交通", "购物", "学习", "娱乐", "转账", "其他"), expenses)
        assertEquals(listOf("生活费", "兼职", "红包", "其他"), incomes)
        assertTrue(repo.categoriesOf(TxType.EXPENSE).all { it.isDefault })

        val books = repo.books().first()
        assertEquals(1, books.size)
        assertEquals("日常", books[0].name)
    }

    @Test
    fun `新建财务账本 数据互不影响`() = runBlocking {
        val secondId = repo.addBook("旅行")
        insert(10.0, TxType.EXPENSE, "餐饮", now, bookId = bookId)
        insert(99.0, TxType.EXPENSE, "购物", now, bookId = secondId)

        assertEquals(1, repo.transactions(bookId).first().size)
        assertEquals(1, repo.transactions(secondId).first().size)
        assertEquals(10.0, repo.sumBetween(bookId, TxType.EXPENSE, 0, now + 10_000), 0.001)
        assertEquals(99.0, repo.sumBetween(secondId, TxType.EXPENSE, 0, now + 10_000), 0.001)
    }

    @Test
    fun `账本改名和归档`() = runBlocking {
        val id = repo.addBook("临时")
        repo.renameBook(id, "旅行")
        assertEquals("旅行", repo.bookById(id)?.name)
        repo.archiveBook(id)
        assertTrue(repo.books().first().none { it.id == id })
    }

    @Test
    fun `支出与收入合计`() = runBlocking {
        val start = Dates.fromLocalDate(java.time.LocalDate.now().withDayOfMonth(1))
        val end = Dates.fromLocalDate(java.time.LocalDate.now().withDayOfMonth(1).plusMonths(1))

        insert(10.0, TxType.EXPENSE, "餐饮", start + 1000)
        insert(20.5, TxType.EXPENSE, "交通", start + 2000)
        insert(100.0, TxType.INCOME, "生活费", start + 3000)

        assertEquals(30.5, repo.sum(bookId, TxType.EXPENSE, start, end).first(), 0.001)
        assertEquals(100.0, repo.sum(bookId, TxType.INCOME, start, end).first(), 0.001)
    }

    @Test
    fun `分类聚合按金额倒序`() = runBlocking {
        val start = Dates.fromLocalDate(java.time.LocalDate.now().withDayOfMonth(1))
        val end = Dates.fromLocalDate(java.time.LocalDate.now().withDayOfMonth(1).plusMonths(1))
        insert(10.0, TxType.EXPENSE, "餐饮", start + 1000)
        insert(5.0, TxType.EXPENSE, "交通", start + 2000)
        insert(30.0, TxType.EXPENSE, "餐饮", start + 3000)

        val sums = repo.categorySums(bookId, TxType.EXPENSE, start, end).first()
        assertEquals(2, sums.size)
        assertEquals("餐饮", sums[0].categoryName)
        assertEquals(40.0, sums[0].total, 0.001)
        assertEquals("交通", sums[1].categoryName)
    }

    @Test
    fun `按天聚合的 SQL 能跑出今天`() = runBlocking {
        val start = Dates.fromLocalDate(java.time.LocalDate.now().withDayOfMonth(1))
        val end = Dates.fromLocalDate(java.time.LocalDate.now().withDayOfMonth(1).plusMonths(1))
        insert(12.0, TxType.EXPENSE, "餐饮", now)

        val daily = repo.dailySums(bookId, TxType.EXPENSE, start, end).first()
        assertTrue(daily.isNotEmpty())
        assertEquals(Dates.dateOf(now), daily.last().day)
        assertEquals(12.0, daily.sumOf { it.total }, 0.001)
    }

    @Test
    fun `预算按账本隔离`() = runBlocking {
        val key = Dates.monthKeyOf(now)
        val secondId = repo.addBook("旅行")
        repo.setBudget(bookId, key, 2000.0)
        repo.setBudget(secondId, key, 500.0)

        assertEquals(2000.0, repo.budgetOf(bookId, key)!!.totalAmount, 0.001)
        assertEquals(500.0, repo.budgetOf(secondId, key)!!.totalAmount, 0.001)

        repo.setBudget(bookId, key, 1500.0)
        assertEquals(1500.0, repo.budgetOf(bookId, key)!!.totalAmount, 0.001)
    }

    @Test
    fun `同来源同金额两分钟内可被去重查到`() = runBlocking {
        assertEquals(0, repo.countRecent(bookId, TxSource.AUTO_WECHAT, 12.5, now - 120_000))
        insert(12.5, TxType.EXPENSE, "餐饮", now, source = TxSource.AUTO_WECHAT)
        assertEquals(1, repo.countRecent(bookId, TxSource.AUTO_WECHAT, 12.5, now - 120_000))
        assertEquals(0, repo.countRecent(bookId, TxSource.AUTO_ALIPAY, 12.5, now - 120_000))
    }

    @Test
    fun `自定义分类可创建且同名不重复`() = runBlocking {
        val created = repo.ensureCategory("宠物", TxType.EXPENSE)
        assertTrue(created.id > 0)
        val again = repo.ensureCategory("宠物", TxType.EXPENSE)
        assertEquals(created.id, again.id)
        assertEquals(8, repo.categoriesOf(TxType.EXPENSE).size)
    }

    @Test
    fun `归档分类不出现在选择列表 但历史账目仍可读`() = runBlocking {
        val dining = repo.categoryByName("餐饮", TxType.EXPENSE)!!
        insert(20.0, TxType.EXPENSE, "餐饮", now, categoryId = dining.id)
        repo.archiveCategory(dining.id)

        assertTrue(repo.categoriesOf(TxType.EXPENSE).none { it.name == "餐饮" })
        val txs = repo.transactions(bookId).first()
        assertEquals("餐饮", txs.first().categoryName)

        val revived = repo.ensureCategory("餐饮", TxType.EXPENSE)
        assertTrue(repo.categoriesOf(TxType.EXPENSE).any { it.id == revived.id })
    }

    @Test
    fun `待确认数量统计（跨账本）`() = runBlocking {
        val secondId = repo.addBook("旅行")
        assertEquals(0, repo.pendingCount().first())
        insert(5.0, TxType.EXPENSE, "餐饮", now, status = TxStatus.PENDING)
        insert(6.0, TxType.EXPENSE, "餐饮", now + 1000, status = TxStatus.PENDING, bookId = secondId)
        assertEquals(2, repo.pendingCount().first())
    }

    @Test
    fun `生活费期初余额查询`() = runBlocking {
        val start = Dates.fromLocalDate(java.time.LocalDate.now().withDayOfMonth(1))
        insert(2000.0, TxType.INCOME, "生活费", start - 86_400_000L)
        insert(30.0, TxType.EXPENSE, "餐饮", start - 86_400_000L)
        assertEquals(2000.0, repo.livingIncomeBefore(bookId, start).first(), 0.001)
        assertEquals(2000.0, repo.incomeBefore(bookId, start).first(), 0.001)
        assertEquals(30.0, repo.expenseBefore(bookId, start).first(), 0.001)
    }

    // ---------- 统计 SQL ----------

    @Test
    fun `区间合计一条 SQL 同时给出支出与收入`() = runBlocking {
        val start = Dates.fromLocalDate(java.time.LocalDate.now().withDayOfMonth(1))
        val end = Dates.fromLocalDate(java.time.LocalDate.now().withDayOfMonth(1).plusMonths(1))
        insert(10.0, TxType.EXPENSE, "餐饮", start + 1000)
        insert(5.0, TxType.EXPENSE, "交通", start + 2000)
        insert(100.0, TxType.INCOME, "生活费", start + 3000)

        val totals = repo.totals(bookId, start, end).first()
        assertEquals(15.0, totals.expense, 0.001)
        assertEquals(100.0, totals.income, 0.001)
    }

    @Test
    fun `按小时聚合 SQL 能定位到当前小时`() = runBlocking {
        val dayStart = Dates.fromLocalDate(java.time.LocalDate.now())
        val dayEnd = Dates.fromLocalDate(java.time.LocalDate.now().plusDays(1))
        insert(9.9, TxType.EXPENSE, "餐饮", now)

        val hourly = repo.hourlySums(bookId, TxType.EXPENSE, dayStart, dayEnd).first()
        assertTrue(hourly.isNotEmpty())
        val expectedHour = Dates.localDateTimeOf(now).hour.toString().padStart(2, '0')
        assertEquals(expectedHour, hourly.last().hour)
        assertEquals(9.9, hourly.sumOf { it.total }, 0.001)
    }

    @Test
    fun `本周区间的合计只统计窗口内`() = runBlocking {
        val today = java.time.LocalDate.now()
        val monday = today.minusDays(((today.dayOfWeek.value - 1).toLong()))
        val start = Dates.fromLocalDate(monday)
        val end = Dates.fromLocalDate(monday.plusDays(7))

        insert(11.0, TxType.EXPENSE, "餐饮", start + 1000)
        insert(99.0, TxType.EXPENSE, "餐饮", start - 1000)
        val totals = repo.totals(bookId, start, end).first()
        assertEquals(11.0, totals.expense, 0.001)
    }

    // ---------- v1.3：搜索 / 汇总 / 精确去重 ----------

    @Test
    fun `搜索按关键词和类型过滤`() = runBlocking {
        val cat = repo.ensureCategory("餐饮", TxType.EXPENSE)
        repo.add(
            TransactionEntity(
                amount = 10.0, type = TxType.EXPENSE, categoryId = cat.id, categoryName = "餐饮",
                note = "公司楼下面馆", merchant = "面馆", timestamp = now, status = TxStatus.NORMAL,
                source = TxSource.MANUAL, bookId = bookId,
            ),
        )
        val cat2 = repo.ensureCategory("交通", TxType.EXPENSE)
        repo.add(
            TransactionEntity(
                amount = 20.0, type = TxType.EXPENSE, categoryId = cat2.id, categoryName = "交通",
                note = "", merchant = "滴滴出行", timestamp = now + 1000, status = TxStatus.NORMAL,
                source = TxSource.MANUAL, bookId = bookId,
            ),
        )

        assertEquals(1, repo.search(bookId, "面馆", null).first().size)
        assertEquals(1, repo.search(bookId, "交通", null).first().size)
        assertEquals(2, repo.search(bookId, "", TxType.EXPENSE).first().size)
        assertEquals(0, repo.search(bookId, "", TxType.INCOME).first().size)
    }

    @Test
    fun `按天汇总只算当天`() = runBlocking {
        val dayStart = Dates.fromLocalDate(java.time.LocalDate.now())
        val dayEnd = Dates.fromLocalDate(java.time.LocalDate.now().plusDays(1))
        insert(10.0, TxType.EXPENSE, "餐饮", now)
        insert(99.0, TxType.EXPENSE, "餐饮", dayStart - 1000)
        assertEquals(10.0, repo.sumBetween(bookId, TxType.EXPENSE, dayStart, dayEnd), 0.001)
    }

    @Test
    fun `导入去重按时间金额商户精确匹配`() = runBlocking {
        val cat = repo.ensureCategory("餐饮", TxType.EXPENSE)
        repo.add(
            TransactionEntity(
                amount = 18.5, type = TxType.EXPENSE, categoryId = cat.id, categoryName = "餐饮",
                note = "", merchant = "瑞幸咖啡", timestamp = now, status = TxStatus.NORMAL,
                source = TxSource.MANUAL, bookId = bookId,
            ),
        )
        assertEquals(1, repo.countExact(bookId, now, 18.5, "瑞幸咖啡"))
        assertEquals(0, repo.countExact(bookId, now, 18.5, "星巴克"))
        assertEquals(0, repo.countExact(bookId, now + 1, 18.5, "瑞幸咖啡"))
    }

    private suspend fun insert(
        amount: Double,
        type: TxType,
        category: String,
        timestamp: Long,
        source: TxSource = TxSource.MANUAL,
        status: TxStatus = TxStatus.NORMAL,
        categoryId: Long = 0L,
        bookId: Long = 1L,
    ) {
        val cat = if (categoryId > 0L) repo.categoryById(categoryId)!! else repo.ensureCategory(category, type)
        repo.add(
            TransactionEntity(
                amount = amount,
                type = type,
                categoryId = cat.id,
                categoryName = cat.name,
                note = "",
                timestamp = timestamp,
                status = status,
                source = source,
                bookId = bookId,
            ),
        )
    }
}
