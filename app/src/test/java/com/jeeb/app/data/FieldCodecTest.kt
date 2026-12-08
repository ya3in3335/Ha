package com.jeeb.app.data

import com.google.common.truth.Truth.assertThat
import com.jeeb.app.data.remote.FieldCodec
import com.jeeb.app.data.remote.TimeValue
import org.junit.Test

class FieldCodecTest {
    @Test fun `round trips all outbox value types preserving int vs double`() {
        val fields = mapOf(
            "name" to "ماء معدني", "quantity" to 20.0, "order" to 3L, "archived" to false,
            "notes" to null, "branchIds" to listOf("a", "b"), "requiredDate" to TimeValue(1_765_000_000_000),
        )
        val decoded = FieldCodec.decode(FieldCodec.encode(fields))
        assertThat(decoded).isEqualTo(fields)
        assertThat(decoded["quantity"]).isInstanceOf(java.lang.Double::class.java)
        assertThat(decoded["order"]).isInstanceOf(java.lang.Long::class.java)
    }
}
