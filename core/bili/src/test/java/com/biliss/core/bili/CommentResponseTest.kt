package com.biliss.core.bili

import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentResponseTest {
  @Test fun 网关拦截不按评论正文解析() {
    val request = Request.Builder().url("https://example.org/").build()
    val network = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
      .message("Blocked").code(412).build()
    val response = network.newBuilder().networkResponse(network).body("Blocked".toResponseBody()).build()
    val error = runCatching { BiliCommentApi.readCommentResponse(response) }.exceptionOrNull() as CommentException
    assertEquals(-412, error.code)
    assertTrue(error.message.orEmpty().contains("HTTP 412，未附带登录凭据"))
  }
}
