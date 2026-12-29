package com.luzhoutv.player;

/**
 * 频道定义：名称 + HLS 直播地址 + 角标。
 * 地址来自“酒城e通”CMS 中「看电视」栏目返回的 lives.m3u8_url。
 */
public class Channel {

    public final String name;
    public final String url;
    public final String tag;
    public final String desc;

    public Channel(String name, String url, String tag, String desc) {
        this.name = name;
        this.url = url;
        this.tag = tag;
        this.desc = desc;
    }

    public static Channel[] defaultChannels() {
        return new Channel[]{
                new Channel("新闻综合频道",
                        "https://m3u8channel.luzhoubs.com/nmip-media/channellive/channel106011/playlist.m3u8",
                        "LZTV-1", "泸州新闻综合 · 时政要闻"),
                new Channel("科教生活频道",
                        "https://m3u8channel.luzhoubs.com/nmip-media/channellive/channel103074/playlist.m3u8",
                        "LZTV-3", "科教 / 生活 / 民生服务")
        };
    }
}