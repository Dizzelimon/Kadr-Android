package app.kadr;

import java.util.Locale;

final class AudioChoice {
    static boolean russian(String code) {
        if(code==null)return false;
        String lang=code.toLowerCase(Locale.ROOT).split("[-_]",2)[0];
        return lang.equals("ru")||lang.equals("rus")||lang.equals("рус")||lang.equals("русский");
    }
    static int best(String[] languages,int saved) {
        if(saved>=0 && saved<languages.length && languages[saved]!=null)return saved;
        for(int i=0;i<languages.length;i++) if(russian(languages[i]))return i;
        return -1;
    }
    static String name(String code){
        if(russian(code))return "Русский";
        if(code==null||code.isEmpty()||code.equalsIgnoreCase("und"))return "Без метки языка";
        String lang=code.toLowerCase(Locale.ROOT).split("[-_]",2)[0];
        switch(lang){
            case "eng": case "en": return "Английский";
            case "deu": case "ger": return "Немецкий";
            case "jpn": return "Японский";
            case "fra": case "fre": return "Французский";
            case "spa": return "Испанский";
            case "kor": return "Корейский";
        }
        String label=new Locale(lang).getDisplayLanguage(new Locale("ru"));
        return label.isEmpty()?code:Character.toUpperCase(label.charAt(0))+label.substring(1);
    }
}
