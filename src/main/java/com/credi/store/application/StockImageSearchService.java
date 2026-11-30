package com.credi.store.application;

import com.credi.store.application.dto.StockImageSuggestionResponse;
import java.text.Normalizer;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * Offline-safe stock photo suggestion service matching Spanish grocery and bakery queries
 * against locally cached real photographs under {@code /assets/products/}.
 *
 * <p>Operates strictly against bundled local assets so search requests never fail when the
 * deployment runs offline without external internet connectivity.</p>
 */
@Service
public class StockImageSearchService {

    private static final int DEFAULT_LIMIT = 8;
    private static final int MAX_LIMIT = 50;
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");

    private static final List<StockEntry> CATALOG = List.of(
            entry("arroz-superior", "Arroz superior 5 kg", "Abarrotes",
                    "/assets/products/arroz-superior.jpg",
                    "https://commons.wikimedia.org/wiki/File:Bag_of_rice_20221028_150305.jpg",
                    "arroz", "superior", "costeno", "grano", "bolsa", "5kg", "menestra", "abarrotes"),
            entry("aceite-vegetal", "Aceite vegetal 1 L", "Abarrotes",
                    "/assets/products/aceite-vegetal.jpg",
                    "https://world.openfoodfacts.org/product/7750243067997",
                    "aceite", "vegetal", "primor", "cocina", "botella", "fritura", "litro"),
            entry("leche-evaporada", "Leche evaporada 400 g", "Lácteos",
                    "/assets/products/leche-evaporada.jpg",
                    "https://world.openfoodfacts.org/product/7751271034081",
                    "leche", "evaporada", "gloria", "tarro", "lata", "lacteo", "desayuno"),
            entry("azucar-rubia", "Azúcar rubia 1 kg", "Abarrotes",
                    "/assets/products/azucar-rubia.jpg",
                    "https://world.openfoodfacts.org/product/7751160000425",
                    "azucar", "rubia", "cartavio", "paramonga", "dulce", "bolsa", "kilo"),
            entry("gaseosa-3l", "Gaseosa 3 L", "Bebidas",
                    "/assets/products/gaseosa-3l.jpg",
                    "https://commons.wikimedia.org/wiki/File:Bottle_of_Inca_Kola.jpg",
                    "gaseosa", "inca kola", "soda", "refresco", "cola", "botella", "bebida"),
            entry("fideos-tallarin", "Fideos tallarín 500 g", "Abarrotes",
                    "/assets/products/fideos-tallarin.jpg",
                    "https://world.openfoodfacts.org/product/7751539000025",
                    "fideos", "tallarin", "pasta", "spaghetti", "don vittorio", "paquete"),
            entry("atun-conserva", "Atún filete en conserva 170 g", "Abarrotes",
                    "/assets/products/atun-conserva.jpg",
                    "https://world.openfoodfacts.org/product/7751158000437",
                    "atun", "filete", "conserva", "pescado", "lata", "enlatado"),
            entry("avena-tradicional", "Avena tradicional 500 g", "Abarrotes",
                    "/assets/products/avena-tradicional.jpg",
                    "https://world.openfoodfacts.org/product/7758574002373",
                    "avena", "hojuelas", "quaker", "cereal", "desayuno", "bolsa"),
            entry("harina-sin-preparar", "Harina sin preparar 1 kg", "Abarrotes",
                    "/assets/products/harina-sin-preparar.jpg",
                    "https://world.openfoodfacts.org/product/7750885016933",
                    "harina", "trigo", "reposteria", "blanca flor", "molitalia", "pan"),
            entry("cafe-instantaneo", "Café instantáneo 190 g", "Abarrotes",
                    "/assets/products/cafe-instantaneo.jpg",
                    "https://commons.wikimedia.org/wiki/File:Instant_Coffee_In_a_Glass_Jar.jpg",
                    "cafe", "instantaneo", "nescafe", "frasco", "soluble", "desayuno"),
            entry("galletas-soda", "Galletas soda pack x6", "Abarrotes",
                    "/assets/products/galletas-soda.jpg",
                    "https://commons.wikimedia.org/wiki/File:HK_food_%E6%A2%B3%E6%89%93%E9%A4%85%E4%B9%BE_Soda_biscuits_crackers_June_2024_R12S_01.jpg",
                    "galletas", "soda", "san jorge", "pack", "snack", "paquete"),
            entry("lentejas-bebe", "Lentejas bebé x Kg", "Abarrotes",
                    "/assets/products/lentejas-bebe.jpg",
                    "https://commons.wikimedia.org/wiki/File:3_types_of_lentil.jpg",
                    "lentejas", "lenteja", "menestra", "legumbre", "granel", "kg", "kilo"),
            entry("frejol-canario", "Frejol canario x Kg", "Abarrotes",
                    "/assets/products/frejol-canario.jpg",
                    "https://commons.wikimedia.org/wiki/File:Mixture_of_beans_(small_red,_cannellini,_pinto,_roman,_red_kidney,_black),_peas_(blackeye,_yellow_split),_and_pardina_lentils_19.jpg",
                    "frejol", "frijol", "canario", "menestra", "grano", "granel", "kg"),
            entry("saco-arroz-50kg", "Saco de arroz mayorista 50 kg", "Abarrotes",
                    "/assets/products/saco-arroz-50kg.jpg",
                    "https://commons.wikimedia.org/wiki/File:AAA_Golden_Boy_Fragrant_Rice_Sack_(1).jpg",
                    "saco", "arroz", "mayorista", "50kg", "costal", "cuotas"),
            entry("yogurt-frutado", "Yogurt frutado 1 L", "Lácteos",
                    "/assets/products/yogurt-frutado.jpg",
                    "https://world.openfoodfacts.org/product/7751271037280",
                    "yogurt", "frutado", "fresa", "gloria", "litro", "lacteo", "botella"),
            entry("mantequilla-sal", "Mantequilla con sal 200 g", "Lácteos",
                    "/assets/products/mantequilla-sal.jpg",
                    "https://world.openfoodfacts.org/product/7751271031080",
                    "mantequilla", "sal", "gloria", "barra", "lacteo", "pan"),
            entry("queso-fresco", "Queso fresco artesanal x Kg", "Lácteos",
                    "/assets/products/queso-fresco.jpg",
                    "https://commons.wikimedia.org/wiki/File:Queso_Fresco_Mexicano.jpg",
                    "queso", "fresco", "artesanal", "lacteo", "kg", "molde"),
            entry("huevos-pardos", "Huevos pardos bandeja x30", "Lácteos",
                    "/assets/products/huevos-pardos.jpg",
                    "https://commons.wikimedia.org/wiki/File:Brown-eggs.jpg",
                    "huevos", "pardos", "huevo", "bandeja", "jaba", "desayuno"),
            entry("agua-mineral", "Agua mineral 2.5 L", "Bebidas",
                    "/assets/products/agua-mineral.jpg",
                    "https://world.openfoodfacts.org/product/7750182007269",
                    "agua", "mineral", "san luis", "botella", "sin gas", "bebida"),
            entry("nectar-durazno", "Néctar de durazno 1 L", "Bebidas",
                    "/assets/products/nectar-durazno.jpg",
                    "https://world.openfoodfacts.org/product/7750182001311",
                    "nectar", "jugo", "durazno", "frugos", "fruta", "bebida", "litro"),
            entry("detergente-polvo", "Detergente en polvo 800 g", "Limpieza",
                    "/assets/products/detergente-polvo.jpg",
                    "https://commons.wikimedia.org/wiki/File:Detergent_powder_with_laundry_enzymes.jpg",
                    "detergente", "polvo", "ropa", "lavado", "bolsa", "limpieza", "ace", "opal"),
            entry("lejia-tradicional", "Lejía tradicional 1 L", "Limpieza",
                    "/assets/products/lejia-tradicional.jpg",
                    "https://commons.wikimedia.org/wiki/File:HK_STT_%E7%9F%B3%E5%A1%98%E5%92%80_Shek_Tong_Tsui_%E5%B1%B1%E9%81%93_4-16_Hill_Road_%E6%A5%AD%E6%98%8C%E5%A4%A7%E5%BB%88_Yip_Cheong_Building_shop_%E4%BD%B3%E5%AF%B6%E9%A3%9F%E5%93%81%E8%B6%85%E7%B4%9A%E5%B8%82%E5%A0%B4_Kai_Bo_Food_Supermarket_bleach_plastic_bottles_September_2022_Px3.jpg",
                    "lejia", "cloro", "desinfectante", "clorox", "limpieza", "botella"),
            entry("papel-higienico", "Papel higiénico x12 rollos", "Limpieza",
                    "/assets/products/papel-higienico.jpg",
                    "https://commons.wikimedia.org/wiki/File:Stacked_rolls_of_toilet_paper,_Tunnicliff%27s_Tavern_(77209).jpg",
                    "papel", "higienico", "rollos", "suave", "elite", "paquete", "limpieza"),
            entry("lavavajillas-pasta", "Lavavajillas pasta 900 g", "Limpieza",
                    "/assets/products/lavavajillas-pasta.jpg",
                    "https://commons.wikimedia.org/wiki/File:Joy_dishwashing.jpg",
                    "lavavajillas", "lava", "vajilla", "pasta", "sapolio", "platos", "cocina"),
            entry("shampoo-familiar", "Shampoo familiar 750 ml", "Otros",
                    "/assets/products/shampoo-familiar.jpg",
                    "https://commons.wikimedia.org/wiki/File:Dove_shampoo_bottle.jpg",
                    "shampoo", "champu", "cabello", "aseo", "cuidado", "personal", "botella"),
            entry("paneton-caja", "Panetón tradicional en caja 900 g", "Panadería",
                    "/assets/products/paneton-caja.jpg",
                    "https://world.openfoodfacts.org/product/7613032657062",
                    "paneton", "donofrio", "caja", "navidad", "panaderia", "bizcocho"),
            entry("jabon-tocador", "Jabón de tocador pack x3", "Otros",
                    "/assets/products/jabon-tocador.jpg",
                    "https://commons.wikimedia.org/wiki/File:Decorative_Soaps.jpg",
                    "jabon", "tocador", "bano", "aseo", "higiene", "pack"),
            entry("pasta-dental", "Pasta dental familiar 150 ml", "Otros",
                    "/assets/products/pasta-dental.jpg",
                    "https://commons.wikimedia.org/wiki/File:Vitis_Dentaid_toothpaste_tube,_Hillegersberg,_Rotterdam_(2021)_01.jpg",
                    "pasta", "dental", "crema", "dientes", "colgate", "cepillo", "higiene"),
            entry("recarga-movil", "Recarga móvil todo operador", "Otros",
                    "/assets/products/recarga-movil.jpg",
                    "https://commons.wikimedia.org/wiki/File:Black_smartphone_in_hand_(Unsplash).jpg",
                    "recarga", "movil", "celular", "saldo", "servicio", "claro", "movistar", "entel"),
            entry("canasta-familiar", "Canasta familiar de abarrotes", "Abarrotes",
                    "/assets/products/canasta-familiar.jpg",
                    "https://commons.wikimedia.org/wiki/File:Healthy_Grocery_Shopping_(Unsplash).jpg",
                    "canasta", "familiar", "combo", "viveres", "abarrotes", "bodega"),
            entry("pan-frances", "Pan francés artesanal", "Panadería",
                    "/assets/products/pan-frances.jpg",
                    "https://commons.wikimedia.org/wiki/File:Pan_franc%C3%A9s_Per%C3%BA.jpg",
                    "pan", "frances", "panaderia", "horneado", "desayuno", "bolsa"),
            entry("pan-yema", "Pan yema tradicional", "Panadería",
                    "/assets/products/pan-yema.jpg",
                    "https://commons.wikimedia.org/wiki/File:Brioche.jpg",
                    "pan", "yema", "brioche", "suave", "panaderia", "desayuno"),
            entry("torta-tres-leches", "Torta tres leches entera", "Panadería",
                    "/assets/products/torta-tres-leches.jpg",
                    "https://commons.wikimedia.org/wiki/File:TresLechesCake.jpg",
                    "torta", "tres leches", "pastel", "queque", "postre", "panaderia"),
            entry("empanada-carne", "Empanada de carne horneada", "Panadería",
                    "/assets/products/empanada-carne.jpg",
                    "https://commons.wikimedia.org/wiki/File:Salte%C3%B1a.jpg",
                    "empanada", "carne", "horneada", "pastel", "panaderia", "bocadito"),
            entry("cafe-pasado", "Café pasado 1 L", "Bebidas",
                    "/assets/products/cafe-pasado.jpg",
                    "https://commons.wikimedia.org/wiki/File:Gradiations_on_Coffee_Carafe.jpg",
                    "cafe", "pasado", "jarra", "bebida", "caliente", "panaderia"),
            entry("bizcocho-chancay", "Bizcocho chancay tradicional", "Panadería",
                    "/assets/products/bizcocho-chancay.jpg",
                    "https://commons.wikimedia.org/wiki/File:Bizcochos_Noel_de_Lerma.jpg",
                    "bizcocho", "chancay", "bollo", "dulce", "panaderia", "merienda")
    );

    /**
     * Constructs the offline-safe stock image search service.
     */
    public StockImageSearchService() {
    }

    /**
     * Searches locally cached stock product images by accent-insensitive label, keyword, or category.
     *
     * @param query optional Spanish search term; blank returns curated defaults
     * @param limit maximum number of suggestions (defaults to 8 when non-positive, capped at 50)
     * @return ranked list of matching {@link StockImageSuggestionResponse} records
     */
    public List<StockImageSuggestionResponse> search(String query, int limit) {
        int safeLimit = limit <= 0 ? DEFAULT_LIMIT : Math.min(limit, MAX_LIMIT);
        String normalizedQuery = normalizeText(query);
        if (normalizedQuery.isEmpty()) {
            return CATALOG.stream()
                    .limit(safeLimit)
                    .map(StockEntry::response)
                    .toList();
        }

        String[] tokens = normalizedQuery.split("\\s+");
        return CATALOG.stream()
                .map(entry -> new ScoredEntry(entry, scoreEntry(entry, normalizedQuery, tokens)))
                .filter(scored -> scored.score() > 0)
                .sorted(Comparator
                        .comparingInt(ScoredEntry::score)
                        .reversed()
                        .thenComparing(s -> s.entry().response().label()))
                .limit(safeLimit)
                .map(scored -> scored.entry().response())
                .toList();
    }

    private int scoreEntry(StockEntry entry, String normalizedQuery, String[] tokens) {
        String label = entry.normalizedLabel();
        String category = entry.normalizedCategory();
        List<String> keywords = entry.normalizedKeywords();

        int score = 0;
        if (label.equals(normalizedQuery)) {
            score += 100;
        } else if (label.startsWith(normalizedQuery)) {
            score += 60;
        } else if (label.contains(normalizedQuery)) {
            score += 40;
        }
        if (category.equals(normalizedQuery)) {
            score += 15;
        }

        for (String token : tokens) {
            if (token.isEmpty()) {
                continue;
            }
            if (keywords.stream().anyMatch(kw -> kw.equals(token))) {
                score += 25;
            } else if (keywords.stream().anyMatch(kw -> kw.startsWith(token))) {
                score += 18;
            } else if (label.contains(token) || keywords.stream().anyMatch(kw -> kw.contains(token))) {
                score += 12;
            } else if (category.contains(token)) {
                score += 5;
            }
        }
        return score;
    }

    private static StockEntry entry(
            String id,
            String label,
            String category,
            String imageUrl,
            String source,
            String... keywords) {
        StockImageSuggestionResponse response = new StockImageSuggestionResponse(
                id, label, category, imageUrl, source);
        List<String> normalizedKeywords = List.of(keywords).stream()
                .map(StockImageSearchService::normalizeText)
                .toList();
        return new StockEntry(
                response,
                normalizeText(label),
                normalizeText(category),
                normalizedKeywords);
    }

    private static String normalizeText(String raw) {
        if (raw == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD);
        return COMBINING_MARKS.matcher(decomposed).replaceAll("")
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    private record StockEntry(
            StockImageSuggestionResponse response,
            String normalizedLabel,
            String normalizedCategory,
            List<String> normalizedKeywords) {
    }

    private record ScoredEntry(StockEntry entry, int score) {
    }
}
