package tw.rcj811.yunweather

import android.app.Application
import tw.rcj811.yunweather.work.RefreshWorker

class YunApp : Application() {
    override fun onCreate() {
        super.onCreate()
        RefreshWorker.createChannel(this)
        RefreshWorker.schedule(this)
    }
}
