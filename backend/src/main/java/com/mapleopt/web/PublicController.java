package com.mapleopt.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.mapleopt.repo.BossRepository;
import com.mapleopt.repo.ListingRepository;
import com.mapleopt.repo.MiscRepository;
import com.mapleopt.repo.SettingsRepository;
import com.mapleopt.service.CharacterService;
import com.mapleopt.service.OptimizerService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.DayOfWeek;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class PublicController {

    public record WatchRequest(@Email String email, String jobGroup, @NotBlank String slot, Integer minStar,
                               Double minPct, Long maxPrice) {
    }

    public record WatchActive(boolean active) {
    }

    private final CharacterService characters;
    private final OptimizerService optimizer;
    private final BossRepository bosses;
    private final ListingRepository listings;
    private final SettingsRepository settings;
    private final MiscRepository misc;
    private final com.mapleopt.service.SundayService sunday;
    private final com.mapleopt.service.RadianceService radiance;

    public PublicController(CharacterService characters, OptimizerService optimizer, BossRepository bosses,
                            ListingRepository listings, SettingsRepository settings, MiscRepository misc,
                            com.mapleopt.service.SundayService sunday, com.mapleopt.service.RadianceService radiance) {
        this.sunday = sunday;
        this.radiance = radiance;
        this.characters = characters;
        this.optimizer = optimizer;
        this.bosses = bosses;
        this.listings = listings;
        this.settings = settings;
        this.misc = misc;
    }

    @GetMapping("/characters/{name}/summary")
    public Map<String, Object> summary(@PathVariable String name,
                                       @RequestParam(required = false) Integer preset,
                                       @RequestParam(defaultValue = "false") boolean refresh) {
        return characters.summary(name, preset, refresh);
    }

    public record AnchorRequest(double siteHwansan) {
    }

    @GetMapping("/characters/{name}/anchor")
    public Map<String, Object> anchor(@PathVariable String name) {
        return characters.anchorInfo(name);
    }

    @org.springframework.web.bind.annotation.PutMapping("/characters/{name}/anchor")
    public Map<String, Object> saveAnchor(@PathVariable String name, @RequestBody AnchorRequest req) {
        return characters.saveAnchor(name, req.siteHwansan());
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/characters/{name}/anchor")
    public Map<String, Object> deleteAnchor(@PathVariable String name) {
        return Map.of("deleted", characters.deleteAnchor(name));
    }

    @GetMapping("/characters/{name}/raw")
    public JsonNode raw(@PathVariable String name, @RequestParam String endpoint) {
        return characters.raw(name, endpoint);
    }

    @PostMapping("/recommend")
    public Map<String, Object> recommend(@RequestBody OptimizerService.Request req) {
        return optimizer.recommend(req);
    }

    @GetMapping("/bosses")
    public List<BossRepository.Boss> bosses() {
        return bosses.all();
    }

    @GetMapping("/modes")
    public List<BossRepository.Mode> modes() {
        return bosses.modes();
    }

    @GetMapping("/listings")
    public List<ListingRepository.Listing> listings(@RequestParam(required = false) String slot,
                                                    @RequestParam(required = false) String setName) {
        return listings.search(slot, setName);
    }

    @GetMapping("/public/settings")
    public Map<String, Object> publicSettings() {
        Map<String, Object> st = sunday.state(false);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("sundayPopupEnabled", st.get("manualEnabled"));
        m.put("isSundayKst", st.get("isSundayKst"));
        m.put("showSundayPopup", st.get("show"));
        m.put("sundayPopupLink", st.get("link"));
        if (st.get("notice") != null) m.put("sundayNotice", st.get("notice"));
        long popupVersion = misc.popupVersion();
        m.put("hasPopupImage", popupVersion > 0);
        m.put("popupVersion", popupVersion);
        m.put("latestWeek", listings.latestWeek().map(Object::toString).orElse(null));
        m.put("demoData", listings.hasDemo());
        return m;
    }

    @GetMapping("/public/popup-image")
    public ResponseEntity<byte[]> popupImage() {
        return misc.popup()
                .map(p -> ResponseEntity.ok()
                        .header(HttpHeaders.CACHE_CONTROL, "max-age=300")
                        .contentType(MediaType.parseMediaType(p.contentType()))
                        .body(p.data()))
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/radiance/listings")
    public Map<String, Object> radianceMarket() {
        return radiance.market();
    }

    @PostMapping("/radiance/watch")
    public Map<String, Object> addWatch(@Valid @RequestBody WatchRequest req) {
        return radiance.register(req.email(), req.jobGroup(), req.slot(), req.minStar() == null ? 0 : req.minStar(),
                req.minPct(), req.maxPrice());
    }

    @GetMapping("/radiance/watch/{token}")
    public Map<String, Object> watch(@PathVariable String token) {
        return radiance.view(token);
    }

    @PutMapping("/radiance/watch/{token}")
    public Map<String, Object> watchActive(@PathVariable String token, @RequestBody WatchActive req) {
        return radiance.setActive(token, req.active());
    }

    @DeleteMapping("/radiance/watch/{token}")
    public Map<String, Object> deleteWatch(@PathVariable String token) {
        radiance.delete(token);
        return Map.of("deleted", true);
    }
}
