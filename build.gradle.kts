
plugins {
    id("com.gtnewhorizons.gtnhconvention")
}

// Фиксируем версию в имени jar, чтобы симлинк в инстансе (mods/axiomlib-0.1.0.jar)
// не ломался из-за git-суффиксов вроде "-main+<hash>-dirty".
tasks.withType<Jar>().configureEach {
    archiveVersion.set("0.1.0")
}
