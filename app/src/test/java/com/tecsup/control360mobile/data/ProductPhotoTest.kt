package com.tecsup.control360mobile.data

import com.google.gson.Gson
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.data.remote.ProductDto
import com.tecsup.control360mobile.data.remote.resolvePhotoUrl
import com.tecsup.control360mobile.data.remote.toModel
import com.tecsup.control360mobile.ui.components.productIllustration
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class ProductPhotoTest {
    private val base = "https://control360.example/warehouse/".toHttpUrl()

    @Test
    fun matchesTheEightCatalogIllustrationsBySku() {
        val expected = mapOf(
            "BEB-011" to R.drawable.product_beb_011,
            "BEB-012" to R.drawable.product_beb_012,
            "ABA-011" to R.drawable.product_aba_011,
            "ABA-012" to R.drawable.product_aba_012,
            "LAC-011" to R.drawable.product_lac_011,
            "LIM-011" to R.drawable.product_lim_011,
            "HIG-011" to R.drawable.product_hig_011,
            "SNA-011" to R.drawable.product_sna_011,
        )
        assertEquals(expected, expected.keys.associateWith { productIllustration(" ${it.lowercase()} ") })
        assertNull(productIllustration("BEB-001"))
        assertNull(productIllustration(null))
    }

    @Test
    fun resolvesAnOptionalPhotoFromTheApiWithoutChangingTheOtherFields() {
        val gson = Gson()
        val response = """{"id":7,"sku":"ABA-001","name":"Arroz","description":"","category":1,"category_name":"Abarrotes","stock":17,"minimum_stock":4,"price":"4.00","is_active":true,"updated_at":"2026-11-28T15:01:00Z","image_url":"media/arroz.webp"}"""
        val product = gson.fromJson(response, ProductDto::class.java).toModel(base)
        assertEquals("https://control360.example/warehouse/media/arroz.webp", product.photoUrl)
        assertEquals("ABA-001", product.sku)
        assertEquals(17, product.stock)
        val noPhoto = gson.fromJson(response.replace(""","image_url":"media/arroz.webp"""", ""), ProductDto::class.java)
        assertNull(noPhoto.toModel(base).photoUrl)
    }

    @Test
    fun acceptsOnlyHttpsPhotoUrlsWithoutCredentials() {
        assertEquals("https://control360.example/products/7.webp", resolvePhotoUrl("/products/7.webp#photo", base))
        assertEquals("https://images.example/7.webp", resolvePhotoUrl("https://images.example/7.webp", base))
        assertNull(resolvePhotoUrl("http://images.example/7.webp", base))
        assertNull(resolvePhotoUrl("https://user:pass@images.example/7.webp", base))
        assertNull(resolvePhotoUrl("file:///images/7.webp", base))
        assertNull(resolvePhotoUrl("  ", base))
    }
}
