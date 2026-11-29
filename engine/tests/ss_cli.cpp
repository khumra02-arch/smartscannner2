// Command-line harness:  ss_cli input.jpg output.pdf [mode 0-3] [rotate]
// Also writes output.pdf.png (processed page) next to the PDF for visual inspection.
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <iterator>
#include <vector>

#include "smartscan.h"

int main(int argc, char** argv) {
    if (argc < 3) {
        std::fprintf(stderr, "usage: %s input output.pdf [mode 0=auto 1=A 2=B 3=C] [rotate]\n", argv[0]);
        return 2;
    }
    std::ifstream f(argv[1], std::ios::binary);
    std::vector<uint8_t> in((std::istreambuf_iterator<char>(f)), std::istreambuf_iterator<char>());
    int mode = argc > 3 ? std::atoi(argv[3]) : 0;
    int rot = argc > 4 ? std::atoi(argv[4]) : 0;
    int rec = 0;
    SSPage* p = ss_process(in.data(), static_cast<int>(in.size()), mode, 1, rot, &rec);
    if (!p) { std::fprintf(stderr, "decode/process failed\n"); return 1; }
    std::printf("size %dx%d used mode %d recommended %d\n", ss_page_width(p), ss_page_height(p),
                ss_page_mode(p), rec);
    int n = 0;
    uint8_t* pdf = ss_build_pdf(&p, 1, 595.276, 841.89, 18, 90, &n);
    if (!pdf) { std::fprintf(stderr, "pdf failed\n"); return 1; }
    std::ofstream(argv[2], std::ios::binary).write(reinterpret_cast<const char*>(pdf), n);
    ss_free(pdf);
    int pn = 0;
    uint8_t* png = ss_page_encode(p, 0, 90, 0, &pn);
    if (png) {
        std::ofstream((std::string(argv[2]) + ".png").c_str(), std::ios::binary)
            .write(reinterpret_cast<const char*>(png), pn);
        ss_free(png);
    }
    ss_page_free(p);
    std::printf("wrote %s (%d bytes)\n", argv[2], n);
    return 0;
}
