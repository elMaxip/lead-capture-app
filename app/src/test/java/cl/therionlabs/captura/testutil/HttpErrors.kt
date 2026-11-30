package cl.therionlabs.captura.testutil

import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response

fun httpException(code: Int): HttpException =
    HttpException(Response.error<Any>(code, "".toResponseBody()))
