package com.tecsup.control360mobile

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tecsup.control360mobile.data.local.OperationsCache
import com.tecsup.control360mobile.data.local.OperationsDatabase
import com.tecsup.control360mobile.domain.RecentKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomCacheTest {
    @Test
    fun snapshotsAndHistoryAreScopedAndCanBeCleared() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, OperationsDatabase::class.java).build()
        try {
            val cache = OperationsCache(database)
            cache.put("account-a", "product/7", """{"id":7}""")
            cache.visit("account-a", RecentKind.PRODUCT, 7, "Producto de prueba")
            cache.visit("account-a", RecentKind.PRODUCT, 7, "Producto actualizado")
            assertEquals("""{"id":7}""", cache.get("account-a", "product/7")?.json)
            assertEquals("Producto actualizado", cache.recent("account-a").single().title)
            assertNull(cache.get("account-b", "product/7"))
            assertTrue(cache.recent("account-b").isEmpty())
            cache.clear()
            assertNull(cache.get("account-a", "product/7"))
            assertTrue(cache.recent("account-a").isEmpty())
        } finally {
            database.close()
        }
    }
}
