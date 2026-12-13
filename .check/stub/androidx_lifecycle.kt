package androidx.lifecycle

open class LiveData<T>(value: T) {
    open val value2: T? = value
}

class MutableLiveData<T> : LiveData<T>(null as T) {
    fun postValue(value: T) {}
    fun setValue(value: T) {}
}
