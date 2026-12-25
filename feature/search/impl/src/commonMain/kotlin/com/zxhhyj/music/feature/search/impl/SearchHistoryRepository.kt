package com.zxhhyj.music.feature.search.impl

/** 最近搜索记录的轻量存储；由 app 层接到设置仓库。 / Tiny store for recent queries, backed by settings in app. */
interface SearchHistoryRepository {
    fun load(): List<String>
    fun save(queries: List<String>)

    companion object {
        /** 测试与默认构造用的内存实现。 / In-memory implementation for tests and the default constructor. */
        fun inMemory(): SearchHistoryRepository = object : SearchHistoryRepository {
            private var queries: List<String> = emptyList()
            override fun load(): List<String> = queries
            override fun save(queries: List<String>) {
                this.queries = queries
            }
        }
    }
}
