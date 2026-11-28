package com.tecsup.control360mobile.data

import com.google.gson.Gson
import com.tecsup.control360mobile.data.remote.ProductDto
import com.tecsup.control360mobile.data.remote.resolvePhotoUrl
import com.tecsup.control360mobile.data.remote.toModel
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class ProductPhotoTest {
    private val base = "https://control360.example/warehouse/".toHttpUrl()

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
