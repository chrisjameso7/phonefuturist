// PF Bench Full test data (photos and credits), delivered with the app through Play Asset Delivery.
// CI fills src/main/assets/pfbench/ by running tools/fetch_bench_assets.py before bundleRelease.
// Debug APKs don't include asset packs; the app then shows "test data not installed".
plugins {
    alias(libs.plugins.android.asset.pack)
}

assetPack {
    packName.set("benchassets")
    dynamicDelivery {
        deliveryType.set("install-time")
    }
}
