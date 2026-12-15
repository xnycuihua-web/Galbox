package cn.galbox;

final class HoshinoGreeting {
    static String at(int hour) {
        if (hour >= 23 || hour < 5)
            return "夜深啦，今天也辛苦了。故事可以明天再续，愿你今晚睡个好觉。";
        if (hour < 11) return "早安呀！今天想从哪一段故事开始？";
        if (hour < 14) return "中午好，吃过饭了吗？我给你留了块小蛋糕。";
        if (hour < 18) return "下午好呀，来陪我读一小段故事吧。";
        return "晚上好，忙了一天，终于等到你啦。";
    }
}
