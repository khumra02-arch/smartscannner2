#include "pdf_writer.h"

#include <zlib.h>

#include <algorithm>
#include <cmath>
#include <stdexcept>
#include <string>

namespace ss {
namespace {

// Locale-independent fixed 3-decimal formatting (never emits a decimal comma).
std::string f3(double v) {
    bool neg = v < 0;
    long long n = std::llround(std::fabs(v) * 1000.0);
    std::string s = std::to_string(n / 1000) + "." + std::to_string(n % 1000 + 1000).substr(1);
    return neg && n != 0 ? "-" + s : s;
}

struct Out {
    std::vector<uint8_t> buf;
    void add(const std::string& s) { buf.insert(buf.end(), s.begin(), s.end()); }
    void add(const std::vector<uint8_t>& d) { buf.insert(buf.end(), d.begin(), d.end()); }
    size_t pos() const { return buf.size(); }
};

std::vector<uint8_t> deflate_bytes(const std::vector<uint8_t>& in) {
    uLongf cap = compressBound(static_cast<uLong>(in.size()));
    std::vector<uint8_t> out(cap);
    if (compress2(out.data(), &cap, in.data(), static_cast<uLong>(in.size()), 9) != Z_OK)
        throw std::runtime_error("zlib compress failed");
    out.resize(cap);
    return out;
}

}  // namespace

std::vector<uint8_t> build_pdf(const std::vector<PdfImage>& pages, double paper_w_pt,
                               double paper_h_pt, double margin_pt) {
    if (pages.empty()) throw std::runtime_error("no pages");
    const int n = static_cast<int>(pages.size());
    const int total = 4 + n * 3;  // objects 1..total-1 (0 is the free entry)
    std::vector<size_t> off(total, 0);
    Out o;
    o.add("%PDF-1.4\n%\xE2\xE3\xCF\xD3\n");

    auto begin = [&](int id) {
        off[id] = o.pos();
        o.add(std::to_string(id) + " 0 obj\n");
    };

    std::string kids;
    for (int i = 0; i < n; ++i) kids += std::to_string(3 + i * 3) + " 0 R ";

    begin(1);
    o.add("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
    begin(2);
    o.add("<< /Type /Pages /Kids [" + kids + "] /Count " + std::to_string(n) + " >>\nendobj\n");

    for (int i = 0; i < n; ++i) {
        const PdfImage& im = pages[i];
        if (im.w <= 0 || im.h <= 0) throw std::runtime_error("bad image size");
        double pw = paper_w_pt, ph = paper_h_pt;
        if (im.w > im.h) std::swap(pw, ph);
        double bw = std::max(1.0, pw - 2 * margin_pt), bh = std::max(1.0, ph - 2 * margin_pt);
        double s = std::min(bw / im.w, bh / im.h);
        double w = im.w * s, h = im.h * s, x = (pw - w) / 2, y = (ph - h) / 2;

        const int page_id = 3 + i * 3, cont_id = page_id + 1, img_id = page_id + 2;
        std::string content = "q " + f3(w) + " 0 0 " + f3(h) + " " + f3(x) + " " + f3(y) +
                              " cm /Im0 Do Q";

        begin(page_id);
        o.add("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + f3(pw) + " " + f3(ph) +
              "] /Resources << /XObject << /Im0 " + std::to_string(img_id) +
              " 0 R >> >> /Contents " + std::to_string(cont_id) + " 0 R >>\nendobj\n");

        begin(cont_id);
        o.add("<< /Length " + std::to_string(content.size()) + " >>\nstream\n" + content +
              "\nendstream\nendobj\n");

        begin(img_id);
        std::vector<uint8_t> payload;
        std::string dict = "<< /Type /XObject /Subtype /Image /Width " + std::to_string(im.w) +
                           " /Height " + std::to_string(im.h);
        if (im.bilevel) {
            payload = deflate_bytes(im.data);
            dict += " /ColorSpace /DeviceGray /BitsPerComponent 1 /Filter /FlateDecode";
        } else {
            payload = im.data;
            dict += " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode";
        }
        dict += " /Length " + std::to_string(payload.size()) + " >>\nstream\n";
        o.add(dict);
        o.add(payload);
        o.add("\nendstream\nendobj\n");
    }

    const int info_id = 3 + n * 3;
    begin(info_id);
    o.add("<< /Producer (Smart Scan & Print) /Creator (Smart Scan & Print) >>\nendobj\n");

    const size_t xref = o.pos();
    std::string x = "xref\n0 " + std::to_string(total) + "\n0000000000 65535 f \n";
    for (int id = 1; id < total; ++id) {
        std::string d = std::to_string(off[id]);
        x += std::string(10 - std::min<size_t>(10, d.size()), '0') + d + " 00000 n \n";
    }
    o.add(x);
    o.add("trailer\n<< /Size " + std::to_string(total) + " /Root 1 0 R /Info " +
          std::to_string(info_id) + " 0 R >>\nstartxref\n" + std::to_string(xref) + "\n%%EOF\n");
    return o.buf;
}

}  // namespace ss
