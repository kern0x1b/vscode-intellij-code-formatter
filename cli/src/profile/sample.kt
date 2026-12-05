package io.github.example.orders

import java.time.Instant
import kotlin.math.max

/**
 * An order with its [items]; [createdAt] is set when the order is placed.
 */
data class Order(val id: Long, val items: List<Item>, val createdAt: Instant = Instant.now())

data class Item(val sku: String, val quantity: Int, val unitPriceCents: Long)

sealed interface Discount {
    fun apply(total: Long): Long

    data class Percent(val value: Int) : Discount {
        override fun apply(total: Long): Long = total - total * value / 100
    }

    object None : Discount {
        override fun apply(total: Long) = total
    }
}

class OrderService(private val repository: OrderRepository, private val discounts: Map<String, Discount>) {
    fun total(order: Order): Long {
        val gross = order.items.sumOf { it.quantity * it.unitPriceCents }
        return max(0L, gross)
    }

    fun describe(order: Order, discountCode: String?) = when (val discount = discounts[discountCode]) {
        null -> "no discount"
        is Discount.Percent -> "percent ${discount.value}"
        else -> "other"
    }

    suspend fun save(order: Order): Result<Long> = runCatching {
        repository.insert(order).also { id -> println("saved $id") }
    }
}

interface OrderRepository {
    suspend fun insert(order: Order): Long
}
