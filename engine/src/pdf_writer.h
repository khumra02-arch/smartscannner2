// Minimal PDF 1.4 writer used by the Smart Scan engine. Has no OpenCV dependency (only zlib).
#pragma once
#include <cstdint>
#include <vector>

namespace ss {

struct PdfImage {
    int w = 0, h = 0;
    // bilevel == true : `data` is packed 1 bit/pixel rows, MSB first, 1 = white, row stride (w+7)/8.
    // bilevel == false: `data` is a complete 3-channel JPEG file.
    bool bilevel = false;
    std::vector<uint8_t> data;
};

// One image per page. Paper size is given in PDF points for portrait orientation; each page is
// rotated to landscape automatically when its image is wider than tall. The image is scaled to fit
// inside the margins without stretching and centred.
std::vector<uint8_t> build_pdf(const std::vector<PdfImage>& pages, double paper_w_pt,
                               double paper_h_pt, double margin_pt);

}  // namespace ss
