package cn.tcm.platform.science.domain;

import java.util.*;
import java.util.regex.Pattern;

/** Pure conservative screening. Inputs are the frozen text, active keywords and readable-product capability. */
public final class ScienceRiskRules {
    private ScienceRiskRules() {}
    public static final String VERSION="science-risk-2026-12-02-v1";
    private static final List<String> HIGH=List.of("诊疗","诊断","治疗","治愈","疗效","有效率","安全性","无副作用","剂量","用量","禁忌","禁用","慎用","孕妇","妊娠","哺乳","儿童用药","特殊人群","方剂使用","煎服","针灸操作","针刺操作","针刺深度");
    private static final List<String> GENERAL=List.of("基础理论","药材","方剂","经络","医学原理","脏腑","气血","辨证","药理","功效","穴位","药性","配伍");
    private static final Pattern DOSE=Pattern.compile("([0-9一二三四五六七八九十百半两]+\\s*(克|毫克|毫升|mg|ml|g)[/／每次日天]?|每[次日天].{0,12}[0-9一二三四五六七八九十]+)",Pattern.CASE_INSENSITIVE);
    public static boolean medicalText(String value){String text=value.toLowerCase(Locale.ROOT);return HIGH.stream().anyMatch(text::contains)||GENERAL.stream().anyMatch(text::contains)||DOSE.matcher(text).find();}
    public static String classify(String value,List<String> keywords,boolean textSelectable) {
        String text=value.toLowerCase(Locale.ROOT);if(HIGH.stream().anyMatch(text::contains)||DOSE.matcher(text).find())return "HIGH";
        if(GENERAL.stream().anyMatch(text::contains))return "GENERAL";
        for(String keyword:keywords)if(!keyword.isBlank()&&text.contains(keyword.toLowerCase(Locale.ROOT)))return "GENERAL";
        if(!textSelectable)return "UNKNOWN";
        return List.of("历史","文化","人物","文献介绍","古籍沿革").stream().anyMatch(text::contains)?"LOW":"UNKNOWN";
    }
    public static boolean declared(Map<String,Object> rights){return rights.get("licenseType")!=null&&!"UNKNOWN".equals(rights.get("licenseType"))&&!Objects.toString(rights.get("copyrightSource"),"").isBlank()&&!Objects.toString(rights.get("authorizationScope"),"").isBlank();}
}
