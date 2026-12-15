package com.platform.storefront.cache;

public sealed interface PageLookup {

    record Hit(CachedPage page) implements PageLookup {}

    record Miss() implements PageLookup {}

    record Unavailable() implements PageLookup {}
}
