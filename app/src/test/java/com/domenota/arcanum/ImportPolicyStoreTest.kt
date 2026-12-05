package com.domenota.arcanum

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[26,35])
class ImportPolicyStoreTest {
    @Test fun remainingChoiceIsDurableBatchLocalAndCannotBeRewritten()=runBlocking<Unit> {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val store=ImportPolicyStore(context)
        val a=java.util.UUID.randomUUID().toString()
        val b=java.util.UUID.randomUUID().toString()
        store.record(a,ImportDuplicatePolicy.ASK)
        store.record(b,ImportDuplicatePolicy.ASK)
        store.applyRemaining(a,ImportDuplicatePolicy.SKIP)
        assertEquals(ImportDuplicatePolicy.SKIP,ImportPolicyStore(context).read(a))
        assertEquals(ImportDuplicatePolicy.ASK,store.read(b))
        assertTrue(runCatching{store.applyRemaining(a,ImportDuplicatePolicy.KEEP_BOTH)}.isFailure)
        assertTrue(runCatching{store.applyRemaining(b,ImportDuplicatePolicy.ASK)}.isFailure)
    }
}
