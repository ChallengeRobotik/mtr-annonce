package fr.mtrcityrail.annonces;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Set;

/** Reprend exactement les règles du site (fonctions slug et pid). */
public final class Ids {
    public static final String SITE = "https://challengerobotik.github.io/MTRCityRail/";
    public static final String DB = "https://mtrcityrail2-default-rtdb.europe-west1.firebasedatabase.app";
    private static final Set<String> LINES = Set.of(("1,2,3,3bis,4,5,6,7,7bis,8,9,10,11,12,13,14,15,16,17,18,a,b,c,d,e,"
            + "h,j,k,l,n,p,r,u,v,t1,t2,t3a,t3b,t4,t5,t6,t7,t8,t9,t10,t11,t12,t13").split(","));

    public static String slug(String n) {
        return Normalizer.normalize(n, Normalizer.Form.NFD)
                .replaceAll("[\\u0300-\\u036f]", "").replaceAll("['’]", "")
                .replaceAll("[^A-Za-z0-9]+", "-").replaceAll("^-|-$", "");
    }

    /** URL d'une station -> identifiant Firebase, ou null si l'URL n'est pas valide. */
    public static String stationId(String url) {
        String u = url.trim();
        if (!u.regionMatches(true, 0, SITE, 0, SITE.length())) return null;
        String[] p = u.substring(SITE.length()).split("/");
        if (p.length != 2) return null;
        String line = p[1].toLowerCase();
        String station;
        try { station = slug(URLDecoder.decode(p[0], StandardCharsets.UTF_8)); }
        catch (IllegalArgumentException e) { return null; }
        if (station.isEmpty() || !LINES.contains(line)) return null;
        return ("mtrcr-" + line + "-" + station).toLowerCase();
    }
}
