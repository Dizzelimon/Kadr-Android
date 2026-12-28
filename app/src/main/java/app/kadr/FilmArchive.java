package app.kadr;

import java.net.URI;

/** Exact full-length Wikimedia Commons files, identified by catalog ID, title and year. */
final class FilmArchive {
    static final String CDN="https://upload.wikimedia.org/wikipedia/commons/";
    private static String match(Library.Film film,int year,String title,String path){
        if(film.year!=year||!Library.normalize(title).equals(film.normalizedTitle))return "";
        return URI.create(CDN+path).toASCIIString();
    }
    static String file(Library.Film f){
        if(f.series||f.personal)return "";
        switch(f.id){
            case "kp-46682":return match(f,1948,"Молодая гвардия","1/1c/1948._Молодая_гвардия.webm");
            case "studio-e9b62eb3941f0d023":
            case "kp-43184":return match(f,1948,"Повесть о настоящем человеке","a/a6/1948._Повесть_о_настоящем_человеке.webm");
            case "studio-1cdaa493d54344b74":
            case "kp-45757":return match(f,1934,"Веселые ребята","c/cd/Веселые_ребята_-_Jolly_Fellows.webm");
            case "kp-45435":return match(f,1934,"Чапаев","3/35/1934_Чапаев.webm");
            case "kp-42657":return match(f,1944,"Иван Грозный","4/4b/Ivan_the_Terrible,_Part_I_(1944)_by_Sergei_Eisenstein.webm");
            case "kp-8387":return match(f,1938,"Александр Невский","b/b4/1938._Александр_Невский.webm");
            case "kp-42146":return match(f,1938,"Руслан и Людмила","0/01/1938._Руслан_и_Людмила.webm");
            case "studio-1d29cf0e946894ddd":
            case "kp-45825":return match(f,1938,"Волга-Волга","f/f8/Волга-Волга._(1938).webm");
            case "kp-45657":return match(f,1941,"Валерий Чкалов","8/87/1941._Валерий_Чкалов.webm");
            case "kp-45062":return match(f,1939,"Ленин в 1918 году","9/92/1939._Ленин_в_1918_году.webm");
            case "kp-43328":return match(f,1945,"Простые люди","a/a2/1945._Простые_люди.webm");
            case "kp-45398":return match(f,1947,"Золушка","6/6f/1947._Золушка.webm");
            case "kp-44054":return match(f,1940,"Светлый путь","c/c0/1940._Светлый_путь.webm");
            case "kp-44915":return match(f,1941,"Конек-Горбунок","5/53/1941._Конёк-горбунок.webm");
            case "kp-45676":return match(f,1939,"Василиса Прекрасная","6/68/1939._Василиса_Прекрасная.webm");
            case "kp-45835":return match(f,1941,"Волшебное зерно","7/7e/Волшебное_зерно_(1941).webm");
            case "kp-43682":return match(f,1941,"Сердца четырех","8/85/1941_Сердца_четырёх.webm");
            case "studio-2a2b2f8b10e548cb6":
            case "kp-45347":return match(f,1950,"Жуковский","9/95/Жуковский_(1950).webm");
            case "kp-43453":return match(f,1949,"Александр Попов","f/f3/1949._Александр_Попов.webm");
            case "studio-e100da78f6ed62dda":return match(f,1953,"Возвращение Василия Бортникова","5/5e/Возвращение_Василия_Бортникова_(1953).webm");
            case "studio-46300891fe2092054":
            case "kp-42350":return match(f,1936,"Цирк","7/7d/1936._Цирк.webm");
            case "kp-252307":return match(f,1936,"Том Сойер","6/6a/1936_Том_Сойер.webm");
            case "studio-3227c8dfd8777cd04":
            case "kp-45063":return match(f,1937,"Ленин в октябре","4/45/Lenin_in_October_(film)_1937.webm");
            case "studio-012ae0c8fd660af67":
            case "kp-43669":return match(f,1938,"Семья Оппенгейм","f/fb/1938._Семья_Оппенгейм.webm");
            case "kp-45575":return match(f,1938,"Болотные солдаты","e/e3/1938_Болотные_солдаты.webm");
            case "kp-42700":return match(f,1942,"Оборона Царицына","a/a4/1942._Оборона_Царицына.webm");
            case "kp-46705":return match(f,1942,"Разгром немецких войск под Москвой","0/0a/1942_Разгром_немецких_войск_под_Москвой.webm");
            case "kp-45067":return match(f,1942,"Ленинград в борьбе","e/e9/Ленинград_в_борьбе_(1942)_документальный_фильм.webm");
            case "studio-b782b4708f1074b2f":return match(f,1946,"В горах Югославии","c/c7/1946._В_горах_Югославии.webm");
            case "kp-42095":return match(f,1953,"Римский-Корсаков","d/dd/Римский_Корсаков_(1953).webm");
            case "kp-45496":return match(f,1953,"Честь товарища","5/55/Честь_товарища_1953_СССР_Приключения_HD.webm");
            default:return "";
        }
    }
}
