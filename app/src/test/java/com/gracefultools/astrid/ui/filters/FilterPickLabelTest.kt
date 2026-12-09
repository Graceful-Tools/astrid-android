package com.gracefultools.astrid.ui.filters

import androidx.test.core.app.ApplicationProvider
import com.gracefultools.astrid.core.CoreJson
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ADEV-703: the "in lists" filter narrows the list and the board by another list (core D77). The
 * core offers one pick per other list, `filter.lists.also_in` with the list's name in `title`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class FilterPickLabelTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun pick(json: String) = CoreJson.decodeFromString(FilterPick.serializer(), json)

    @Test
    fun `ADEV-703 an Also in pick says the list's name`() {
        val launch = pick("""{"field":"filterInLists","value":"list:l2","titleKey":"filter.lists.also_in","title":"Launch","isSelected":false}""")
        assertEquals("Also in Launch", launch.label(context))
    }

    @Test
    fun `ADEV-703 a saved list the reader cannot see says so`() {
        val gone = pick("""{"field":"filterInLists","value":"list:gone","titleKey":"filter.lists.also_in_unavailable","isSelected":true}""")
        assertEquals("Also in a list you can't see", gone.label(context))
    }

    @Test
    fun `ADEV-703 a pick with no title reads its key as before`() {
        val inAList = pick("""{"field":"filterInLists","value":"in_list","titleKey":"filter.lists.in_a_list","isSelected":false}""")
        assertEquals("In a list", inAList.label(context))
    }
}
