// Engine regression test. Runs the pipeline on synthetic phone photos of an invoice (tests/data)
// and checks that the ink of the clean page is preserved, the PDF is well formed, and bad input is
// rejected cleanly. Usage: engine_test <data-dir>
#include <opencv2/imgcodecs.hpp>
#include <opencv2/imgproc.hpp>

#include <cstdio>
#include <fstream>
#include <iterator>
#include <string>
#include <vector>

#include "smartscan.h"

static std::vector<uint8_t> readFile(const std::string& p) {
    std::ifstream f(p, std::ios::binary);
    return std::vector<uint8_t>((std::istreambuf_iterator<char>(f)), std::istreambuf_iterator<char>());
}

static int failures = 0;
#define CHECK(cond, ...)                                  \
    do {                                                  \
        if (!(cond)) {                                    \
            ++failures;                                   \
            std::printf("  FAIL: " __VA_ARGS__);          \
            std::printf("\n");                            \
        }                                                 \
    } while (0)

static cv::Mat inkMask(const cv::Mat& gray) { return gray < 128; }

int main(int argc, char** argv) {
    std::string dir = argc > 1 ? argv[1] : "tests/data";
    cv::Mat clean = cv::imread(dir + "/clean_page.png", cv::IMREAD_GRAYSCALE);
    if (clean.empty()) { std::printf("missing clean_page.png in %s\n", dir.c_str()); return 2; }
    cv::Mat gt = inkMask(clean), gtDil;
    cv::dilate(gt, gtDil, cv::Mat::ones(5, 5, CV_8U));
    double gtCount = cv::countNonZero(gt);

    struct Case { const char* file; double minRecall; };
    const Case cases[] = {{"photo_normal.jpg", 0.93}, {"photo_rot_shadow.jpg", 0.80},
                          {"photo_poor.jpg", 0.85},   {"photo_light.jpg", 0.93},
                          {"photo_tight.jpg", 0.90}};
    std::vector<SSPage*> keep;
    for (const Case& c : cases) {
        std::printf("%s\n", c.file);
        std::vector<uint8_t> data = readFile(dir + "/" + c.file);
        CHECK(!data.empty(), "cannot read %s", c.file);
        for (int mode : {SS_MODE_BW, SS_MODE_SAVER}) {
            int rec = -1;
            SSPage* p = ss_process(data.data(), static_cast<int>(data.size()), mode, 1, 0, &rec);
            CHECK(p != nullptr, "process failed");
            if (!p) continue;
            int n = 0;
            uint8_t* png = ss_page_encode(p, 0, 90, 0, &n);
            CHECK(png != nullptr, "encode failed");
            cv::Mat out = cv::imdecode(cv::Mat(1, n, CV_8UC1, png), cv::IMREAD_GRAYSCALE);
            ss_free(png);
            cv::resize(out, out, clean.size(), 0, 0, cv::INTER_AREA);
            cv::Mat oi = inkMask(out), oiDil;
            cv::dilate(oi, oiDil, cv::Mat::ones(5, 5, CV_8U));
            cv::Mat hit;
            cv::bitwise_and(gt, oiDil, hit);
            double recall = cv::countNonZero(hit) / gtCount;
            std::printf("  mode %d recall %.3f (min %.2f) recommended %d\n", mode, recall,
                        c.minRecall, rec);
            // Saver mode is allowed to lose a little more than Smart B&W.
            CHECK(recall >= c.minRecall - (mode == SS_MODE_SAVER ? 0.05 : 0.0), "recall too low");
            CHECK(ss_page_mode(p) == mode, "wrong mode reported");
            if (mode == SS_MODE_BW) keep.push_back(p); else ss_page_free(p);
        }
    }

    std::printf("pdf\n");
    int len = 0;
    uint8_t* pdf = ss_build_pdf(keep.data(), static_cast<int>(keep.size()), 595.276, 841.89, 18, 90, &len);
    CHECK(pdf != nullptr && len > 1000, "pdf build failed");
    if (pdf) {
        std::string s(reinterpret_cast<char*>(pdf), static_cast<size_t>(len));
        CHECK(s.rfind("%PDF-1.4", 0) == 0, "missing header");
        CHECK(s.find("%%EOF") != std::string::npos, "missing trailer");
        std::string cnt = "/Count " + std::to_string(keep.size());
        CHECK(s.find(cnt) != std::string::npos, "page count");
        ss_free(pdf);
    }
    for (SSPage* p : keep) ss_page_free(p);

    std::printf("bad input\n");
    uint8_t junk[64] = {1, 2, 3};
    CHECK(ss_process(junk, 64, SS_MODE_AUTO, 1, 0, nullptr) == nullptr, "junk should be rejected");
    CHECK(ss_process(nullptr, 0, SS_MODE_AUTO, 1, 0, nullptr) == nullptr, "null should be rejected");

    std::printf(failures ? "FAILED (%d)\n" : "ALL PASSED\n", failures);
    return failures ? 1 : 0;
}
