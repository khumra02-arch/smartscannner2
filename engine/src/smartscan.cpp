// Smart Scan engine. Line-for-line port of prototype/engine_proto.py (validated with OpenCV 5).
#include "smartscan.h"

#include <opencv2/core.hpp>
#include <opencv2/imgcodecs.hpp>
#include <opencv2/imgproc.hpp>
#include <opencv2/photo.hpp>

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <vector>

#include "pdf_writer.h"

struct SSPage {
    cv::Mat img;  // CV_8UC1 (modes B, C: values 0/255) or CV_8UC3 BGR (mode A)
    int mode = SS_MODE_BW;
};

namespace {

constexpr int kMaxSide = 2480;  // working resolution cap (A4 long edge at ~212 dpi)
using Quad = std::array<cv::Point2f, 4>;

float dist(const cv::Point2f& a, const cv::Point2f& b) { return std::hypot(a.x - b.x, a.y - b.y); }

// tl, tr, br, bl
Quad orderQuad(const std::vector<cv::Point2f>& p) {
    int tl = 0, tr = 0, br = 0, bl = 0;
    for (int i = 1; i < 4; ++i) {
        float s = p[i].x + p[i].y, d = p[i].y - p[i].x;
        if (s < p[tl].x + p[tl].y) tl = i;
        if (s > p[br].x + p[br].y) br = i;
        if (d < p[tr].y - p[tr].x) tr = i;
        if (d > p[bl].y - p[bl].x) bl = i;
    }
    return {p[tl], p[tr], p[br], p[bl]};
}

bool detectDocument(const cv::Mat& img, Quad& out) {
    cv::Mat sm;
    double sc = 900.0 / std::max(img.cols, img.rows);
    if (sc < 1.0) cv::resize(img, sm, cv::Size(), sc, sc, cv::INTER_AREA);
    else sm = img;
    sc = static_cast<double>(sm.cols) / img.cols;

    cv::Mat g;
    cv::cvtColor(sm, g, cv::COLOR_BGR2GRAY);
    cv::GaussianBlur(g, g, cv::Size(7, 7), 0);

    cv::Mat th, ed;
    cv::threshold(g, th, 0, 255, cv::THRESH_BINARY | cv::THRESH_OTSU);
    cv::morphologyEx(th, th, cv::MORPH_CLOSE,
                     cv::getStructuringElement(cv::MORPH_RECT, cv::Size(15, 15)));
    cv::Canny(g, ed, 40, 120);
    cv::dilate(ed, ed, cv::Mat::ones(5, 5, CV_8U));

    const double total = static_cast<double>(sm.rows) * sm.cols;
    double bestArea = 0;
    std::vector<cv::Point2f> best;
    const cv::Mat* masks[2] = {&th, &ed};
    for (const cv::Mat* m : masks) {
        std::vector<std::vector<cv::Point>> cs;
        cv::findContours(*m, cs, cv::RETR_LIST, cv::CHAIN_APPROX_SIMPLE);
        std::sort(cs.begin(), cs.end(), [](const std::vector<cv::Point>& a,
                                           const std::vector<cv::Point>& b) {
            return cv::contourArea(a) > cv::contourArea(b);
        });
        for (size_t i = 0; i < cs.size() && i < 5; ++i) {
            double area = cv::contourArea(cs[i]);
            if (area < 0.2 * total || area > 0.98 * total) continue;
            std::vector<cv::Point> hull, ap;
            cv::convexHull(cs[i], hull);
            cv::approxPolyDP(hull, ap, 0.02 * cv::arcLength(hull, true), true);
            std::vector<cv::Point2f> q;
            if (ap.size() == 4) {
                for (const auto& p : ap) q.emplace_back(static_cast<float>(p.x), static_cast<float>(p.y));
            } else {
                cv::Point2f pts[4];
                cv::minAreaRect(hull).points(pts);
                q.assign(pts, pts + 4);
            }
            double qa = cv::contourArea(q);
            if (qa > bestArea) { bestArea = qa; best = q; }
        }
    }
    if (best.size() != 4) return false;
    for (auto& p : best) { p.x = static_cast<float>(p.x / sc); p.y = static_cast<float>(p.y / sc); }
    out = orderQuad(best);
    return true;
}

cv::Mat warpQuad(const cv::Mat& img, const Quad& q) {
    float W = std::max(dist(q[0], q[1]), dist(q[3], q[2]));
    float H = std::max(dist(q[0], q[3]), dist(q[1], q[2]));
    int w = static_cast<int>(W), h = static_cast<int>(H);
    if (w < 50 || h < 50) return img.clone();
    cv::Point2f src[4] = {q[0], q[1], q[2], q[3]};
    cv::Point2f dst[4] = {{0.f, 0.f}, {w - 1.f, 0.f}, {w - 1.f, h - 1.f}, {0.f, h - 1.f}};
    cv::Mat M = cv::getPerspectiveTransform(src, dst), out;
    cv::warpPerspective(img, out, M, cv::Size(w, h), cv::INTER_CUBIC, cv::BORDER_REPLICATE);
    return out;
}

// Fine rotation (|angle| <= 10 deg) estimated from the horizontal ink projection.
cv::Mat deskew(const cv::Mat& img) {
    cv::Mat g, bw;
    cv::cvtColor(img, g, cv::COLOR_BGR2GRAY);
    cv::resize(g, g, cv::Size(), 0.25, 0.25, cv::INTER_AREA);
    cv::adaptiveThreshold(g, bw, 255, cv::ADAPTIVE_THRESH_GAUSSIAN_C, cv::THRESH_BINARY_INV, 21, 12);
    auto score = [&](double a) {
        cv::Mat M = cv::getRotationMatrix2D(cv::Point2f(bw.cols / 2.f, bw.rows / 2.f), a, 1.0), r, rows;
        cv::warpAffine(bw, r, M, bw.size());
        cv::reduce(r, rows, 1, cv::REDUCE_SUM, CV_64F);
        cv::Scalar mean, sd;
        cv::meanStdDev(rows, mean, sd);
        return sd[0] * sd[0];
    };
    double best = 0, bestScore = -1;
    for (int k = -10; k <= 10; ++k) {  // coarse: 1 degree steps
        double sc = score(k);
        if (sc > bestScore) { bestScore = sc; best = k; }
    }
    const double centre = best;
    for (int k = -3; k <= 3; ++k) {  // fine: 0.25 degree steps around the best
        double a = centre + k * 0.25, sc = score(a);
        if (sc > bestScore) { bestScore = sc; best = a; }
    }
    if (std::fabs(best) < 0.4) return img;
    cv::Mat M = cv::getRotationMatrix2D(cv::Point2f(img.cols / 2.f, img.rows / 2.f), best, 1.0), out;
    cv::warpAffine(img, out, M, img.size(), cv::INTER_LINEAR, cv::BORDER_REPLICATE);
    return out;
}

// Shadow and background removal: divide every channel by its estimated paper illumination.
cv::Mat flatten(const cv::Mat& img) {
    std::vector<cv::Mat> ch, res;
    cv::split(img, ch);
    int k = std::max(15, (std::min(img.cols, img.rows) / 30) | 1);
    if (k % 2 == 0) ++k;
    cv::Mat ker = cv::getStructuringElement(cv::MORPH_ELLIPSE, cv::Size(k, k));
    for (const cv::Mat& c : ch) {
        cv::Mat bg, out;
        cv::morphologyEx(c, bg, cv::MORPH_CLOSE, ker);
        cv::medianBlur(bg, bg, k);
        cv::GaussianBlur(bg, bg, cv::Size(0, 0), k / 2.0);
        cv::divide(c, bg, out, 255.0);
        res.push_back(out);
    }
    cv::Mat merged;
    cv::merge(res, merged);
    return merged;
}

cv::Mat sharpen(const cv::Mat& img, double amt) {
    cv::Mat bl, out;
    cv::GaussianBlur(img, bl, cv::Size(0, 0), 1.2);
    cv::addWeighted(img, 1.0 + amt, bl, -amt, 0, out);
    return out;
}

// Returns CV_8UC1 with values 0 / 255. The min-channel keeps coloured ink (stamps, blue pens) dark.
cv::Mat toBW(const cv::Mat& flat, int mode) {
    std::vector<cv::Mat> ch;
    cv::split(flat, ch);
    cv::Mat mn;
    cv::min(ch[0], ch[1], mn);
    cv::min(mn, ch[2], mn);
    cv::GaussianBlur(mn, mn, cv::Size(3, 3), 0);

    int bs = std::max(31, (std::min(mn.cols, mn.rows) / 20) | 1);
    if (bs % 2 == 0) ++bs;
    const double C = (mode == SS_MODE_BW) ? 12 : 24;
    cv::Mat bw;
    cv::adaptiveThreshold(mn, bw, 255, cv::ADAPTIVE_THRESH_GAUSSIAN_C, cv::THRESH_BINARY, bs, C);
    cv::Mat m;
    cv::compare(mn, 90, m, cv::CMP_LT);
    bw.setTo(0, m);
    cv::compare(mn, 215, m, cv::CMP_GT);
    bw.setTo(255, m);

    // Remove noise specks only: tiny AND not truly dark. Real dots, diacritics and strokes are dark.
    cv::Mat inv = 255 - bw, lab, stats, cent;
    int n = cv::connectedComponentsWithStats(inv, lab, stats, cent, 8, CV_32S);
    std::vector<uint8_t> minv(n, 255);
    for (int y = 0; y < lab.rows; ++y) {
        const int* lp = lab.ptr<int>(y);
        const uint8_t* mp = mn.ptr<uint8_t>(y);
        for (int x = 0; x < lab.cols; ++x)
            if (lp[x] > 0 && mp[x] < minv[lp[x]]) minv[lp[x]] = mp[x];
    }
    const int small = (mode == SS_MODE_SAVER) ? 8 : 5;
    const int dark = (mode == SS_MODE_SAVER) ? 140 : 150;
    std::vector<uint8_t> keep(n, 1);
    keep[0] = 0;
    for (int i = 1; i < n; ++i) {
        int area = stats.at<int>(i, cv::CC_STAT_AREA);
        if (area < small || (area < 40 && minv[i] > dark)) keep[i] = 0;
    }
    cv::Mat out(bw.size(), CV_8UC1, cv::Scalar(255));
    for (int y = 0; y < lab.rows; ++y) {
        const int* lp = lab.ptr<int>(y);
        uint8_t* op = out.ptr<uint8_t>(y);
        for (int x = 0; x < lab.cols; ++x)
            if (lp[x] > 0 && keep[lp[x]]) op[x] = 0;
    }
    return out;
}

// CamScanner-like clean colour: white paper, rich ink. Input is the flattened (shadow-free) page.
cv::Mat magicColor(const cv::Mat& flat) {
    cv::Mat g, small;
    cv::cvtColor(flat, g, cv::COLOR_BGR2GRAY);
    cv::resize(g, small, cv::Size(), 0.25, 0.25, cv::INTER_AREA);
    std::vector<uint8_t> v(small.begin<uint8_t>(), small.end<uint8_t>());
    size_t idx = static_cast<size_t>(v.size() * 0.015);
    std::nth_element(v.begin(), v.begin() + idx, v.end());
    double lo = std::min<double>(v[idx], 90.0);
    cv::Mat lut(1, 256, CV_8UC1);
    for (int i = 0; i < 256; ++i) {
        double t = std::clamp((i - lo) * 255.0 / std::max(1.0, 232.0 - lo), 0.0, 255.0);
        lut.at<uint8_t>(i) = cv::saturate_cast<uint8_t>(255.0 * std::pow(t / 255.0, 1.15));
    }
    cv::Mat out;
    cv::LUT(flat, lut, out);
    return sharpen(out, 0.6);
}

// Black & white only: wipe dense speckle left along the page edges (table, shadow, torn edge).
// A side is cleaned only when its edge band holds many tiny specks (clean margins hold < 50).
void cleanEdgeNoise(cv::Mat& bw) {
    const int H = bw.rows, W = bw.cols, block = 16;
    const int bh = std::max(1, static_cast<int>(0.12 * H)), bwid = std::max(1, static_cast<int>(0.12 * W));
    cv::Mat ink, lab, st, cen;
    cv::compare(bw, 0, ink, cv::CMP_EQ);
    int n = cv::connectedComponentsWithStats(ink, lab, st, cen, 8);
    auto specks = [&](const cv::Rect& r) {
        std::vector<uint8_t> seen(static_cast<size_t>(n), 0);
        int cnt = 0;
        for (int y = r.y; y < r.y + r.height; ++y) {
            const int* lp = lab.ptr<int>(y);
            for (int x = r.x; x < r.x + r.width; ++x) {
                int id = lp[x];
                if (id > 0 && !seen[id]) {
                    seen[id] = 1;
                    if (st.at<int>(id, cv::CC_STAT_AREA) < 60) ++cnt;
                }
            }
        }
        return cnt;
    };
    cv::Mat band = cv::Mat::zeros(H, W, CV_8UC1);
    if (specks(cv::Rect(0, 0, W, bh)) > 150) band.rowRange(0, bh).setTo(255);
    if (specks(cv::Rect(0, H - bh, W, bh)) > 150) band.rowRange(H - bh, H).setTo(255);
    if (specks(cv::Rect(0, 0, bwid, H)) > 150) band.colRange(0, bwid).setTo(255);
    if (specks(cv::Rect(W - bwid, 0, bwid, H)) > 150) band.colRange(W - bwid, W).setTo(255);
    if (cv::countNonZero(band) == 0) return;

    cv::Mat inv, d;
    inv = ink.clone();
    inv.convertTo(inv, CV_32F, 1.0 / 255.0);
    cv::blur(inv, d, cv::Size(block, block));
    cv::Mat dense;
    cv::compare(d, 0.22, dense, cv::CMP_GT);
    cv::bitwise_and(dense, band, dense);
    cv::dilate(dense, dense, cv::getStructuringElement(cv::MORPH_RECT, cv::Size(block, block)));
    cv::bitwise_and(dense, band, dense);
    bw.setTo(255, dense);

    cv::compare(bw, 0, ink, cv::CMP_EQ);
    n = cv::connectedComponentsWithStats(ink, lab, st, cen, 8);
    std::vector<uint8_t> small(static_cast<size_t>(n), 0);
    for (int i = 1; i < n; ++i) small[i] = st.at<int>(i, cv::CC_STAT_AREA) < 40 ? 1 : 0;
    for (int y = 0; y < H; ++y) {
        const uint8_t* bp = band.ptr<uint8_t>(y);
        const int* lp = lab.ptr<int>(y);
        uint8_t* op = bw.ptr<uint8_t>(y);
        for (int x = 0; x < W; ++x)
            if (bp[x] && small[lp[x]]) op[x] = 255;
    }
}

// Mask of the paper (255 inside, shrunk a little). Empty when the paper cannot be told apart from
// dark surroundings, in which case nothing is cleaned. Used to whiten the table around the page.
cv::Mat paperMask(const cv::Mat& doc) {
    double sc = std::min(1.0, 500.0 / std::max(doc.cols, doc.rows));
    cv::Mat sm;
    if (sc < 1.0) cv::resize(doc, sm, cv::Size(), sc, sc, cv::INTER_AREA);
    else sm = doc.clone();
    cv::Mat g;
    cv::cvtColor(sm, g, cv::COLOR_BGR2GRAY);
    cv::GaussianBlur(g, g, cv::Size(9, 9), 0);

    int hist[256] = {0};
    for (int y = 0; y < g.rows; ++y) {
        const uint8_t* p = g.ptr<uint8_t>(y);
        for (int x = 0; x < g.cols; ++x) ++hist[p[x]];
    }
    const double total = static_cast<double>(g.rows) * g.cols;
    double cum = 0;
    int level = 255;
    for (int i = 0; i < 256; ++i) {
        cum += hist[i];
        if (cum >= 0.9 * total) { level = i; break; }
    }
    if (level < 80) return cv::Mat();

    cv::Mat th;
    cv::threshold(g, th, 0.45 * level, 255, cv::THRESH_BINARY);
    if (total - cv::countNonZero(th) < 0.02 * total) return cv::Mat();

    const int pad = 12;
    cv::copyMakeBorder(th, th, pad, pad, pad, pad, cv::BORDER_CONSTANT, cv::Scalar(0));
    cv::morphologyEx(th, th, cv::MORPH_CLOSE, cv::getStructuringElement(cv::MORPH_ELLIPSE, cv::Size(21, 21)));
    std::vector<std::vector<cv::Point>> cs;
    cv::findContours(th, cs, cv::RETR_EXTERNAL, cv::CHAIN_APPROX_SIMPLE);
    if (cs.empty()) return cv::Mat();
    size_t best = 0;
    double bestArea = -1;
    for (size_t i = 0; i < cs.size(); ++i) {
        double a = cv::contourArea(cs[i]);
        if (a > bestArea) { bestArea = a; best = i; }
    }
    std::vector<cv::Point> hull;
    cv::convexHull(cs[best], hull);
    cv::Mat filled = cv::Mat::zeros(th.size(), CV_8UC1);
    std::vector<std::vector<cv::Point>> hulls{hull};
    cv::drawContours(filled, hulls, -1, cv::Scalar(255), cv::FILLED);
    filled = filled(cv::Rect(pad, pad, filled.cols - 2 * pad, filled.rows - 2 * pad)).clone();
    double frac = cv::countNonZero(filled) / (static_cast<double>(filled.rows) * filled.cols);
    if (frac < 0.4 || frac > 0.995) return cv::Mat();

    int k = std::max(3, static_cast<int>(0.012 * std::max(filled.cols, filled.rows)) | 1);
    cv::erode(filled, filled, cv::getStructuringElement(cv::MORPH_RECT, cv::Size(k, k)));
    cv::Mat full;
    cv::resize(filled, full, doc.size(), 0, 0, cv::INTER_NEAREST);
    return full;
}

// A = colour/photo content, C = dark-heavy document, B = ordinary document.
int recommendMode(const cv::Mat& doc) {
    cv::Mat small = doc;
    if (std::max(doc.cols, doc.rows) > 640) {
        double s = 640.0 / std::max(doc.cols, doc.rows);
        cv::resize(doc, small, cv::Size(), s, s, cv::INTER_AREA);
    }
    cv::Mat flat = flatten(small), hsv, mn;
    cv::cvtColor(flat, hsv, cv::COLOR_BGR2HSV);
    std::vector<cv::Mat> h, c;
    cv::split(hsv, h);
    cv::Mat satMask = h[1] > 70, valMask = h[2] > 60, colour;
    cv::bitwise_and(satMask, valMask, colour);
    cv::split(flat, c);
    cv::min(c[0], c[1], mn);
    cv::min(mn, c[2], mn);
    cv::Mat darkMask;
    cv::compare(mn, 110, darkMask, cv::CMP_LT);
    double total = static_cast<double>(flat.rows) * flat.cols;
    if (cv::countNonZero(colour) / total > 0.25) return SS_MODE_MAGIC;
    if (cv::countNonZero(darkMask) / total > 0.12) return SS_MODE_SAVER;
    return SS_MODE_BW;
}

uint8_t* dupBuffer(const std::vector<uint8_t>& v, int* len) {
    if (v.empty()) return nullptr;
    uint8_t* p = static_cast<uint8_t*>(std::malloc(v.size()));
    if (!p) return nullptr;
    std::memcpy(p, v.data(), v.size());
    if (len) *len = static_cast<int>(v.size());
    return p;
}

}  // namespace

extern "C" {

SS_API SSPage* ss_process(const uint8_t* data, int len, int mode, int crop, int rotate_deg,
                          int* recommended) {
    try {
        if (!data || len <= 0) return nullptr;
        cv::Mat raw(1, len, CV_8UC1, const_cast<uint8_t*>(data));
        cv::Mat img = cv::imdecode(raw, cv::IMREAD_COLOR);  // honours EXIF orientation
        if (img.empty()) return nullptr;

        int mx = std::max(img.cols, img.rows);
        if (mx > kMaxSide) {
            double s = static_cast<double>(kMaxSide) / mx;
            cv::resize(img, img, cv::Size(), s, s, cv::INTER_AREA);
        }
        switch (((rotate_deg % 360) + 360) % 360) {
            case 90: cv::rotate(img, img, cv::ROTATE_90_CLOCKWISE); break;
            case 180: cv::rotate(img, img, cv::ROTATE_180); break;
            case 270: cv::rotate(img, img, cv::ROTATE_90_COUNTERCLOCKWISE); break;
            default: break;
        }

        cv::Mat doc = img;
        Quad q;
        if (crop && detectDocument(img, q)) {
            doc = warpQuad(img, q);
            if (!paperMask(doc).empty()) {  // second pass: trim table still visible around the page
                Quad q2;
                if (detectDocument(doc, q2)) {
                    double a2 = cv::contourArea(std::vector<cv::Point2f>(q2.begin(), q2.end()));
                    double ta = static_cast<double>(doc.cols) * doc.rows;
                    if (a2 > 0.6 * ta && a2 < 0.97 * ta) doc = warpQuad(doc, q2);
                }
            }
        }
        doc = deskew(doc);

        int rec = recommendMode(doc);
        if (recommended) *recommended = rec;
        int use = (mode == SS_MODE_AUTO) ? rec : mode;
        if (use < SS_MODE_ORIGINAL || use > SS_MODE_GRAY) use = SS_MODE_BW;

        auto* page = new SSPage();
        page->mode = use;
        if (use == SS_MODE_ORIGINAL) {
            page->img = sharpen(doc, 0.3);
        } else {
            cv::Mat flat = flatten(doc);
            if (use == SS_MODE_MAGIC) {
                page->img = magicColor(flat);
            } else if (use == SS_MODE_GRAY) {
                cv::Mat gray;
                cv::cvtColor(magicColor(flat), gray, cv::COLOR_BGR2GRAY);
                cv::cvtColor(gray, page->img, cv::COLOR_GRAY2BGR);  // stays 3-channel so the PDF writer uses JPEG
            } else {
                page->img = toBW(sharpen(flat, 0.5), use);
            }
        }
        cv::Mat pm = paperMask(doc);
        if (!pm.empty()) {
            cv::Mat outside;
            cv::compare(pm, 0, outside, cv::CMP_EQ);
            page->img.setTo(cv::Scalar::all(255), outside);
        }
        if (use == SS_MODE_BW || use == SS_MODE_SAVER) cleanEdgeNoise(page->img);
        return page;
    } catch (...) {
        return nullptr;
    }
}

SS_API int ss_page_width(const SSPage* p) { return p ? p->img.cols : 0; }
SS_API int ss_page_height(const SSPage* p) { return p ? p->img.rows : 0; }
SS_API int ss_page_mode(const SSPage* p) { return p ? p->mode : 0; }

SS_API uint8_t* ss_page_encode(const SSPage* p, int fmt, int quality, int max_side, int* out_len) {
    try {
        if (!p || p->img.empty()) return nullptr;
        cv::Mat img = p->img;
        int mx = std::max(img.cols, img.rows);
        if (max_side > 0 && mx > max_side) {
            double s = static_cast<double>(max_side) / mx;
            cv::resize(img, img, cv::Size(), s, s, cv::INTER_AREA);
        }
        std::vector<uint8_t> buf;
        if (fmt == 1) {
            cv::imencode(".jpg", img, buf, {cv::IMWRITE_JPEG_QUALITY, std::clamp(quality, 30, 100)});
        } else {
            cv::imencode(".png", img, buf, {cv::IMWRITE_PNG_COMPRESSION, 6});
        }
        return dupBuffer(buf, out_len);
    } catch (...) {
        return nullptr;
    }
}

SS_API void ss_page_free(SSPage* p) { delete p; }

SS_API uint8_t* ss_build_pdf(SSPage** pages, int n, double paper_w_pt, double paper_h_pt,
                             double margin_pt, int jpeg_quality, int* out_len) {
    try {
        if (!pages || n <= 0) return nullptr;
        std::vector<ss::PdfImage> imgs;
        for (int i = 0; i < n; ++i) {
            const cv::Mat& m = pages[i]->img;
            ss::PdfImage pi;
            pi.w = m.cols;
            pi.h = m.rows;
            if (m.channels() == 1) {
                pi.bilevel = true;
                const int stride = (m.cols + 7) / 8;
                pi.data.assign(static_cast<size_t>(stride) * m.rows, 0);
                for (int y = 0; y < m.rows; ++y) {
                    const uint8_t* row = m.ptr<uint8_t>(y);
                    uint8_t* dst = &pi.data[static_cast<size_t>(y) * stride];
                    for (int x = 0; x < m.cols; ++x)
                        if (row[x] > 127) dst[x >> 3] |= static_cast<uint8_t>(0x80 >> (x & 7));
                }
            } else {
                cv::imencode(".jpg", m, pi.data,
                             {cv::IMWRITE_JPEG_QUALITY, std::clamp(jpeg_quality, 30, 100)});
            }
            imgs.push_back(std::move(pi));
        }
        return dupBuffer(ss::build_pdf(imgs, paper_w_pt, paper_h_pt, margin_pt), out_len);
    } catch (...) {
        return nullptr;
    }
}

SS_API uint8_t* ss_decode_preview(const uint8_t* data, int len, int rotate_deg, int max_side,
                                  int* out_len) {
    try {
        if (!data || len <= 0) return nullptr;
        cv::Mat raw(1, len, CV_8UC1, const_cast<uint8_t*>(data));
        cv::Mat img = cv::imdecode(raw, cv::IMREAD_COLOR);
        if (img.empty()) return nullptr;
        int mx = std::max(img.cols, img.rows);
        if (max_side > 0 && mx > max_side) {
            double s = static_cast<double>(max_side) / mx;
            cv::resize(img, img, cv::Size(), s, s, cv::INTER_AREA);
        }
        switch (((rotate_deg % 360) + 360) % 360) {
            case 90: cv::rotate(img, img, cv::ROTATE_90_CLOCKWISE); break;
            case 180: cv::rotate(img, img, cv::ROTATE_180); break;
            case 270: cv::rotate(img, img, cv::ROTATE_90_COUNTERCLOCKWISE); break;
            default: break;
        }
        std::vector<uint8_t> buf;
        cv::imencode(".jpg", img, buf, {cv::IMWRITE_JPEG_QUALITY, 88});
        return dupBuffer(buf, out_len);
    } catch (...) {
        return nullptr;
    }
}

SS_API void ss_free(void* p) { std::free(p); }
SS_API const char* ss_version(void) { return "1.0.0"; }

}  // extern "C"
