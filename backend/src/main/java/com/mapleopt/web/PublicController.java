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

    public record WatchRequest(@NotBlank @Email String email, @NotBlank String slot, Integer minStar,
                               String potential, Long maxPrice) {
    }

    private final CharacterService characters;
    private final OptimizerService optimizer;
    private final BossRepository bosses;
    private final ListingRepository listings;
    private final SettingsRepository settings;
    private final MiscRepository misc;

    public PublicController(CharacterService characters, OptimizerService optimizer, BossRepository bosses,
                            ListingRepository listings, SettingsRepository settings, MiscRepository misc) {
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
        boolean sunday = ZonedDateTime.now(ZoneId.of("Asia/Seoul")).getDayOfWeek() == DayOfWeek.SUNDAY;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("sundayPopupEnabled", settings.getBool("sunday_popup_enabled"));
        m.put("isSundayKst", sunday);
        m.put("showSundayPopup", sunday && settings.getBool("sunday_popup_enabled"));
        m.put("sundayPopupLink", settings.get("sunday_popup_link", "https://maplestory.nexon.com/News/Event"));
        m.put("hasPopupImage", misc.popup().isPresent());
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

    @PostMapping("/radiance/watch")
    public Map<String, String> addWatch(@Valid @RequestBody WatchRequest req) {
        misc.addWatch(req.email(), req.slot(), req.minStar() == null ? 0 : req.minStar(), req.potential(), req.maxPrice());
        return Map.of("message", "알림 조건을 저장했습니다. (목업: 실제 알림은 발송되지 않습니다)");
    }

    @GetMapping("/radiance/watch")
    public List<MiscRepository.RadianceWatch> watches(@RequestParam String email) {
        if (email.isBlank()) throw new ApiException(HttpStatus.BAD_REQUEST, "이메일을 입력해 주세요.");
        return misc.watches(email);
    }
}
