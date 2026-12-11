package cn.tcm.platform.community.domain;

import cn.tcm.platform.common.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;

/** Immutable, bounded literal policy. No regex, model verdict or implicit global exception. */
public final class CommunityRiskPolicy {
 public static final Set<String> TARGETS=Set.of("POST","COMMENT","ARTICLE","SECTION_APPLICATION");
 private static final Set<String> THEMES=Set.of("ORDINARY","MEDICAL_CLAIM","PERSONAL_ADVICE","PRODUCT","QUALIFICATION","CONFLICT","PRIVACY");
 private static final Set<String> FIELDS=Set.of("TITLE","BODY","BOTH");
 private static final Set<String> CLASSES=Set.of("ORDINARY","PROFESSIONAL","HIGH_SENSITIVITY");
 private static final Set<String> RULE_FIELDS=Set.of("id","enabled","theme","targets","field","any","all","exceptions","action","reviewClass","message");
 public record Rule(String id,boolean enabled,String theme,Set<String> targets,String field,List<String> any,List<String> all,List<String> exceptions,String action,String reviewClass,String message){
  public Rule{targets=Set.copyOf(targets);any=List.copyOf(any);all=List.copyOf(all);exceptions=List.copyOf(exceptions);}
 }
 private final long id;private final int version;private final JsonNode config;private final List<Rule> rules;
 private CommunityRiskPolicy(long id,int version,JsonNode config,List<Rule> rules){this.id=id;this.version=version;this.config=config.deepCopy();this.rules=List.copyOf(rules);}
 public long id(){return id;}public int version(){return version;}public JsonNode config(){return config.deepCopy();}public List<Rule> rules(){return rules;}
 public static CommunityRiskPolicy parse(long id,int version,JsonNode input){
  if(id<1||version<1)throw invalid("政策版本身份无效");
  object(input,Set.of("schemaVersion","rules"));
  if(!input.path("schemaVersion").isIntegralNumber()||!input.path("schemaVersion").canConvertToInt()||input.path("schemaVersion").asInt()!=1)throw invalid("不支持的风险政策格式");
  var list=input.get("rules");if(list==null||!list.isArray()||list.size()>100||input.toString().length()>100000)throw invalid("风险规则数量或总长度超限");
  var ids=new HashSet<String>();var rules=new ArrayList<Rule>();
  for(var node:list){
   object(node,RULE_FIELDS);String key=string(node,"id",64);if(!key.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}")||!ids.add(key))throw invalid("规则ID格式错误或重复");
   var enabled=node.get("enabled");if(enabled==null||!enabled.isBoolean())throw invalid("规则启用状态必须为布尔值");
   String theme=choice(node,"theme",THEMES),field=choice(node,"field",FIELDS),action=choice(node,"action",Set.of("WARN","HOLD")),review=choice(node,"reviewClass",CLASSES);
   if(Set.of("MEDICAL_CLAIM","PERSONAL_ADVICE").contains(theme)&&review.equals("ORDINARY"))throw invalid("医学主题不能声明为普通放行类别");
   var target=node.get("targets");if(target==null||!target.isArray()||target.isEmpty()||target.size()>TARGETS.size())throw invalid("规则适用对象无效");
   var targets=new LinkedHashSet<String>();for(var value:target){if(!value.isTextual()||!TARGETS.contains(value.asText())||!targets.add(value.asText()))throw invalid("规则适用对象未知或重复");}
   List<String> any=terms(node,"any"),all=terms(node,"all"),exceptions=terms(node,"exceptions");if(any.isEmpty()&&all.isEmpty())throw invalid("规则至少需要一个触发条件");
   rules.add(new Rule(key,enabled.asBoolean(),theme,targets,field,any,all,exceptions,action,review,string(node,"message",300)));
  }
  return new CommunityRiskPolicy(id,version,input,rules);
 }
 private static List<String> terms(JsonNode node,String field){var list=node.get(field);if(list==null||!list.isArray()||list.size()>20)throw invalid("条件和例外必须为有界词列表");var result=new ArrayList<String>();var seen=new HashSet<String>();for(var term:list){if(!term.isTextual())throw invalid("条件和例外必须为文字");String value=material(term.asText(),120);if(!seen.add(value.toLowerCase(Locale.ROOT)))throw invalid("同一条件列表不允许重复词语");result.add(value);}return List.copyOf(result);}
 private static void object(JsonNode node,Set<String> fields){if(node==null||!node.isObject())throw invalid("风险配置必须为对象");node.fieldNames().forEachRemaining(key->{if(!fields.contains(key))throw invalid("未知风险配置字段");});if(node.size()!=fields.size())throw invalid("风险配置缺少必需字段");}
 private static String string(JsonNode node,String field,int max){var value=node.get(field);if(value==null||!value.isTextual())throw invalid("风险配置文字字段无效");return material(value.asText(),max);}
 private static String material(String raw,int max){if(raw.indexOf(0)>=0||raw.codePoints().anyMatch(c->Character.isISOControl(c)&&c!='\n'&&c!='\t'))throw invalid("风险配置含无效字符");String value=raw.strip();if(value.isEmpty()||value.codePointCount(0,value.length())>max)throw invalid("风险配置文字为空或超限");return value;}
 private static String choice(JsonNode node,String field,Set<String> choices){String value=string(node,field,40);if(!choices.contains(value))throw invalid("风险配置枚举值无效");return value;}
 private static ApiException invalid(String message){return ApiException.invalid(message);}
}
