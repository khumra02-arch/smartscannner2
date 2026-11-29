/*
 * Smart Scan engine: C API shared by the Android (JNI) and Windows (P/Invoke) apps.
 * All processing is local. The caller's original file is never modified; the engine only ever
 * returns new data.
 */
#ifndef SMARTSCAN_H
#define SMARTSCAN_H

#include <stdint.h>

#ifdef _WIN32
#define SS_API __declspec(dllexport)
#else
#define SS_API __attribute__((visibility("default")))
#endif

#ifdef __cplusplus
extern "C" {
#endif

enum {
    SS_MODE_AUTO = 0,      /* let the engine pick (see recommended) */
    SS_MODE_ORIGINAL = 1,  /* A: crop/perspective/deskew only, colours preserved */
    SS_MODE_BW = 2,        /* B: smart black & white */
    SS_MODE_SAVER = 3,     /* C: extreme toner saver */
    SS_MODE_MAGIC = 4,     /* clean colour, white paper (CamScanner-like) */
    SS_MODE_GRAY = 5       /* clean grayscale */
};

typedef struct SSPage SSPage;

/* Decode an encoded image (JPEG/PNG/WEBP/BMP...) and run the pipeline.
 * mode      : SS_MODE_*
 * crop      : non-zero = detect the page, crop and correct perspective
 * rotate_deg: 0, 90, 180 or 270 (clockwise) applied before processing
 * recommended (optional): receives the recommended SS_MODE_* for this image
 * Returns NULL when the data cannot be decoded. Free with ss_page_free. */
SS_API SSPage* ss_process(const uint8_t* data, int len, int mode, int crop, int rotate_deg,
                          int* recommended);

SS_API int ss_page_width(const SSPage* p);
SS_API int ss_page_height(const SSPage* p);
SS_API int ss_page_mode(const SSPage* p); /* mode actually applied (never AUTO) */

/* Encode the processed page. fmt: 0 = PNG, 1 = JPEG. max_side > 0 downsizes (for previews).
 * Returns a malloc'd buffer (free with ss_free) or NULL. */
SS_API uint8_t* ss_page_encode(const SSPage* p, int fmt, int quality, int max_side, int* out_len);

SS_API void ss_page_free(SSPage* p);

/* Build a PDF (one page per SSPage, in order). Paper size in points, portrait orientation
 * (A4 = 595.276 x 841.89); landscape is chosen per page automatically.
 * jpeg_quality applies to colour (Original mode) pages. Returns malloc'd buffer or NULL. */
SS_API uint8_t* ss_build_pdf(SSPage** pages, int n, double paper_w_pt, double paper_h_pt,
                             double margin_pt, int jpeg_quality, int* out_len);

/* JPEG preview of the untouched original (EXIF orientation + rotation only), for before/after views. */
SS_API uint8_t* ss_decode_preview(const uint8_t* data, int len, int rotate_deg, int max_side,
                                  int* out_len);

SS_API void ss_free(void* p);
SS_API const char* ss_version(void);

#ifdef __cplusplus
}
#endif
#endif
