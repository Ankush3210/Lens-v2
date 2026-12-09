package com.ankush.offlinelens;

public class LanguageItem {
    public final String code;
    public final String name;
    public boolean isDownloaded;
    public boolean isDownloading;

    public LanguageItem(String code, String name) {
        this.code = code;
        this.name = name;
    }
}
