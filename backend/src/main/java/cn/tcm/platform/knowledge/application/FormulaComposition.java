package cn.tcm.platform.knowledge.application;

import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Pattern;
import static cn.tcm.platform.common.ApiException.invalid;

/** Literal transcription only. No dose conversion, distribution of shared amounts or role inference. */
final class FormulaComposition {
    private static final String OPEN="（(【[〔《", CLOSE="）)】]〕》";
    private static final String UNIT="毫克|千克|公斤|公克|毫升|升|克|斤|两|兩|钱|錢|分|厘|铢|銖|合|斗|枚|粒|片|个|個|只|条|條|根|枝|丸|撮|盏|碗|寸|尺|具|张|對|对|双|束|握|钱匕|方寸匕|kg|mg|ml|g";
    private static final Pattern NUMBER=Pattern.compile("([0-9０-９]{1,8}(?:[.．][0-9０-９]{1,4})?)\\h*("+UNIT+")$",Pattern.CASE_INSENSITIVE);
    private static final Pattern TEXT=Pattern.compile("(?:各|共)?(?:适量|適量|少许|少許|等分|[零〇一二三四五六七八九十百千万半两兩]+(?:"+UNIT+")半?)$");
    private static final Pattern AMOUNT=Pattern.compile("[0-9０-９]|[零〇一二三四五六七八九十百半](?:"+UNIT+")");
    record Part(String raw,String name,String doseText,BigDecimal doseValue,String doseUnit,
                boolean checkDose,List<HerbMatches.Match> matches){}

    static List<Part> parse(String text,HerbMatches herbs){
        var parts=new ArrayList<Part>();
        var closing=new ArrayDeque<Character>();
        int start=0;
        for(int i=0;i<text.length();i++){
            char ch=text.charAt(i);
            int open=OPEN.indexOf(ch);
            if(open>=0)closing.push(CLOSE.charAt(open));
            else if(CLOSE.indexOf(ch)>=0){
                if(closing.isEmpty()||closing.pop()!=ch)throw invalid("组成括号不配对，请校对后重试");
            }else if(closing.isEmpty() && "，,、;；。\r\n".indexOf(ch)>=0){
                append(parts,text.substring(start,i).strip(),herbs);
                start=i+1;
            }
        }
        if(!closing.isEmpty())throw invalid("组成括号未闭合，请校对后重试");
        append(parts,text.substring(start).strip(),herbs);
        if(parts.isEmpty())throw invalid("请输入方剂组成");
        return parts;
    }

    private static void append(List<Part> parts,String raw,HerbMatches herbs){
        if(raw.isBlank())return;
        if(parts.size()>=100)throw invalid("每次最多解析 100 味");
        if(raw.length()>160)throw invalid("第 "+(parts.size()+1)+" 项超过 160 字符，请检查分隔符");
        var exact=herbs.find(raw,List.of());
        if(!exact.isEmpty()){
            parts.add(new Part(raw,raw,"",null,null,true,exact));
            return;
        }
        // Mask bracketed processing notes without moving character offsets.
        var mask=new StringBuilder(raw);
        int depth=0, firstNote=raw.length();
        for(int i=0;i<raw.length();i++){
            char ch=raw.charAt(i);
            if(OPEN.indexOf(ch)>=0){depth++;firstNote=Math.min(firstNote,i);}
            if(depth>0)mask.setCharAt(i,' ');
            if(CLOSE.indexOf(ch)>=0)depth--;
        }
        String plain=mask.toString().stripTrailing();
        var number=NUMBER.matcher(plain);
        var literal=TEXT.matcher(plain);
        int cut=plain.length();
        String unit=null;
        BigDecimal value=null;
        if(number.find()){
            cut=number.start();
            var amount=new BigDecimal(HerbMatches.display(number.group(1)));
            if(amount.signum()>0){
                value=amount;
                unit=number.group(2);
            }
        }else if(literal.find())cut=literal.start();
        String prefix=plain.substring(0,cut);
        var earlier=AMOUNT.matcher(prefix);
        boolean complex=earlier.find();
        if(complex)cut=earlier.start();
        while(cut>0 && cut<plain.length() && "各共约約余餘半至-~～—./． ".indexOf(raw.charAt(cut-1))>=0){
            if(raw.charAt(cut-1)!=' ')complex=true;
            cut--;
        }
        if(complex){value=null;unit=null;}
        // Keep every preparation note in the candidate key. Never match a stripped base automatically.
        String name=raw.substring(0,cut).strip()+raw.substring(plain.length()).strip();
        if(firstNote>=cut && firstNote<plain.length())name=raw;
        if(cut==0 || name.isBlank()){
            name=raw;
            value=null;
            unit=null;
        }
        String dose=raw.substring(Math.min(cut,firstNote)).strip();
        parts.add(new Part(raw,name,dose,value,unit,value==null||firstNote<raw.length(),herbs.find(name,List.of())));
    }
}
