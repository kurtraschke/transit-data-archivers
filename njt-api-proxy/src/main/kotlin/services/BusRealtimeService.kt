package systems.choochoo.transit_data_archivers.njt.services

import okhttp3.ResponseBody
import retrofit2.Call
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.POST
import systems.choochoo.transit_data_archivers.njt.model.AuthenticateUserResponse
import java.util.concurrent.CompletableFuture

internal interface BusRealtimeService : RealtimeService {
    @FormUrlEncoded
    @POST("api/GTFSG2/authenticateUser")
    override fun authenticateUser(
        @Field("username") username: String,
        @Field("password") password: String
    ): Call<AuthenticateUserResponse>

    @FormUrlEncoded
    @POST("api/GTFSG2/getGTFS")
    override fun getGTFS(@Field("token") token: String): CompletableFuture<ResponseBody>

    @FormUrlEncoded
    @POST("api/GTFSG2/getAlerts")
    override fun getAlerts(@Field("token") token: String): CompletableFuture<ResponseBody>

    @FormUrlEncoded
    @POST("api/GTFSG2/getTripUpdates")
    override fun getTripUpdates(@Field("token") token: String): CompletableFuture<ResponseBody>

    @FormUrlEncoded
    @POST("api/GTFSG2/getVehiclePositions")
    override fun getVehiclePositions(@Field("token") token: String): CompletableFuture<ResponseBody>
}