package com.mapleopt.web;

import com.mapleopt.calc.SetCatalog;
import com.mapleopt.calc.StarforceCalculator;
import com.mapleopt.repo.BossRepository;
import com.mapleopt.repo.ListingRepository;
import com.mapleopt.repo.MiscRepository;
import com.mapleopt.repo.SettingsRepository;
import com.mapleopt.service.BossCutService;
import com.mapleopt.service.CalibrationService;
import com.mapleopt.service.ListingImportService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    public record SampleRequest(String characterName, Integer bossId, Double sitePercent, Double siteHwansan) {
    }

    public record MaterialRequest(String itemName, Long unitPrice, String week) {
    }

    private final SettingsRepository settings;
    private final ListingRepository listings;
    private final BossRepository bosses;
    private final MiscRepository misc;
    private final ListingImportService importer;
    private final CalibrationService calibration;
    private final SetCatalog sets;
    private final BossCutService bossCut;
    private final com.mapleopt.service.SundayService sunday;
    private final com.mapleopt.service.RadianceService radiance;

    public AdminController(SettingsRepository settings, ListingRepository listings, BossRepository bosses,
                           MiscRepository misc, ListingImportService importer, CalibrationService calibration,
                           SetCatalog sets, BossCutService bossCut, com.mapleopt.service.SundayService sunday,
                           com.mapleopt.service.RadianceService radiance) {
        this.sunday = sunday;
        this.radiance = radiance;
        this.bossCut = bossCut;
        this.settings = settings;
        this.listings = listings;
        this.bosses = bosses;
        this.misc = misc;
        this.importer = importer;
        this.calibration = calibration;
        this.sets = sets;
    }

    @GetMapping("/ping")
    public Map<String, Boolean> ping() {
        return Map.of("ok", true);
    }

    @GetMapping("/settings")
    public List<SettingsRepository.Setting> settings() {
        return settings.all();
    }

    @PutMapping("/settings")
    public Map<String, String> putSettings(@RequestBody Map<String, String> body) {
        body.forEach(settings::put);
        return Map.of("message", "저장했습니다.");
    }

    @PostMapping("/popup-image")
    public Map<String, String> popupImage(@RequestPart("file") MultipartFile file) throws IOException {
        String type = file.getContentType();
        if (type == null || !type.startsWith("image/")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "이미지 파일만 올릴 수 있습니다.");
        }
        misc.savePopup(type, file.getBytes());
        return Map.of("message", "팝업 이미지를 저장했습니다.");
    }

    @PostMapping("/listings/upload")
    public Map<String, Object> upload(@RequestPart("file") MultipartFile file) throws IOException {
        Map<String, Object> r = new java.util.LinkedHashMap<>(importer.importCsv(file.getInputStream()));
        try {
            r.put("radiance", radiance.runAll());
        } catch (Exception e) {
            r.put("radianceError", e.getMessage());
        }
        return r;
    }

    @GetMapping("/sunday-status")
    public Map<String, Object> sundayStatus(@RequestParam(defaultValue = "false") boolean refresh) {
        return sunday.state(refresh);
    }

    @GetMapping("/radiance")
    public Map<String, Object> radianceWatches() {
        return Map.of("watches", radiance.adminList());
    }

    @PostMapping("/radiance/run")
    public Map<String, Object> radianceRun() {
        return radiance.runAll();
    }

    @GetMapping("/listings")
    public List<ListingRepository.Listing> listingsByWeek(@RequestParam(required = false) String week) {
        if (week == null || week.isBlank()) return listings.latest();
        return listings.byWeek(LocalDate.parse(week));
    }

    @DeleteMapping("/listings/{id}")
    public Map<String, Integer> deleteListing(@PathVariable long id) {
        return Map.of("deleted", listings.delete(id));
    }

    @DeleteMapping("/demo")
    public Map<String, Integer> deleteDemo() {
        int l = listings.deleteDemo();
        int b = bosses.clearDemo();
        return Map.of("listingsDeleted", l, "bossesCleared", b);
    }

    @PutMapping("/materials")
    public Map<String, String> material(@RequestBody MaterialRequest req) {
        if (req.itemName() == null || req.unitPrice() == null || req.unitPrice() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "아이템명과 가격을 입력해 주세요.");
        }
        LocalDate week = req.week() == null || req.week().isBlank() ? LocalDate.now() : LocalDate.parse(req.week());
        listings.upsertMaterial(req.itemName(), week, req.unitPrice());
        return Map.of("message", "저장했습니다.");
    }

    @PostMapping("/bosses")
    public Map<String, Integer> createBoss(@RequestBody BossRepository.Boss b) {
        return Map.of("created", bosses.create(b));
    }

    @PutMapping("/bosses/{id}")
    public Map<String, Integer> updateBoss(@PathVariable int id, @RequestBody BossRepository.Boss b) {
        return Map.of("updated", bosses.update(id, b));
    }

    @DeleteMapping("/bosses/{id}")
    public Map<String, Integer> deleteBoss(@PathVariable int id) {
        return Map.of("deleted", bosses.delete(id));
    }

    @PostMapping("/bosscut/upload")
    public Map<String, Object> uploadBossCut(@RequestPart("files") List<MultipartFile> files) throws IOException {
        if (files == null || files.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CSV 파일을 선택해 주세요.");
        }
        List<Map.Entry<String, java.io.InputStream>> in = new java.util.ArrayList<>();
        for (MultipartFile f : files) {
            in.add(Map.entry(f.getOriginalFilename() == null ? "upload.csv" : f.getOriginalFilename(), f.getInputStream()));
        }
        return bossCut.importFiles(in);
    }

    @GetMapping("/bosscut")
    public Map<String, Object> bossCutSummary() {
        return bossCut.summary();
    }

    @PostMapping("/bosscut/refit")
    public Map<String, Object> refitBossCut() {
        return bossCut.refit();
    }

    @PostMapping("/bosscut/calibrate")
    public Map<String, Object> calibrateBossCut() {
        return bossCut.calibrate();
    }

    @DeleteMapping("/bosscut/{nickname}")
    public Map<String, Integer> deleteBossCut(@PathVariable String nickname) {
        return Map.of("deleted", bossCut.deleteNickname(nickname));
    }

    @PostMapping("/calibration")
    public Map<String, Object> addSample(@RequestBody SampleRequest req) {
        if (req.characterName() == null || req.bossId() == null || req.sitePercent() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "닉네임, 보스, 사이트 배율을 입력해 주세요.");
        }
        return calibration.addSample(req.characterName(), req.bossId(), req.sitePercent(), req.siteHwansan());
    }

    @GetMapping("/calibration")
    public List<MiscRepository.CalibrationSample> samples(@RequestParam(required = false) Integer bossId) {
        return misc.samples(bossId);
    }

    @DeleteMapping("/calibration/{id}")
    public Map<String, Integer> deleteSample(@PathVariable long id) {
        return Map.of("deleted", misc.deleteSample(id));
    }

    @PostMapping("/calibration/apply")
    public Map<String, Object> applyCalibration() {
        return calibration.apply();
    }

    @GetMapping("/starforce")
    public Map<Integer, StarforceCalculator.Rate> starforce() {
        return misc.starforceRates();
    }

    @PutMapping("/starforce")
    public Map<String, String> putStarforce(@RequestBody List<StarforceCalculator.Rate> rates) {
        misc.replaceStarforce(rates);
        return Map.of("message", rates.size() + "개 구간을 저장했습니다.");
    }

    @GetMapping("/hexa")
    public List<MiscRepository.HexaCoef> hexa() {
        return misc.hexaCoefs();
    }

    @PutMapping("/hexa")
    public Map<String, String> putHexa(@RequestBody MiscRepository.HexaCoef h) {
        misc.upsertHexa(h);
        return Map.of("message", "저장했습니다.");
    }

    @DeleteMapping("/hexa/{job}")
    public Map<String, Integer> deleteHexa(@PathVariable String job) {
        return Map.of("deleted", misc.deleteHexa(job));
    }

    @PostMapping("/reload-sets")
    public Map<String, String> reloadSets() {
        sets.reload();
        return Map.of("message", "세트 테이블을 다시 읽었습니다.");
    }
}
