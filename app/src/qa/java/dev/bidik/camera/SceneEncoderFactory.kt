package dev.bidik.camera

import android.content.Context

/** Production variants intentionally do not load unapproved research models. */
internal object SceneEncoderFactory {
 fun create(context:Context):SceneEncoder?=null
}
