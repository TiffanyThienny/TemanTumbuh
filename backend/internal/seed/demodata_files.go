package seed

import (
	"bytes"
	"fmt"
	"image"
	"image/color"
	"image/png"
	"strings"
)

// Placeholder files for the demo data set (TT-025). They are not learning material: the PDF and the
// PNG say "DEMO" and explain that they are placeholders.

// asciiPDF keeps printable ASCII and escapes the PDF string delimiters.
func asciiPDF(s string) string {
	var b strings.Builder
	for _, r := range s {
		switch {
		case r == '(' || r == ')' || r == '\\':
			b.WriteByte('\\')
			b.WriteRune(r)
		case r >= 32 && r < 127:
			b.WriteRune(r)
		default:
			b.WriteByte('-')
		}
	}
	return b.String()
}

// demoPlaceholderPDF returns a one-page PDF that says DEMO and names the demo material.
func demoPlaceholderPDF(title string) []byte {
	lines := []struct {
		size int
		y    int
		text string
	}{
		{48, 720, "DEMO"},
		{14, 670, "File contoh untuk data demo TemanTumbuh."},
		{14, 648, "Ini bukan materi pembelajaran."},
		{12, 610, "Materi: " + title},
		{12, 590, "Placeholder file for the TemanTumbuh demo data set; not learning material."},
	}
	var content strings.Builder
	for _, l := range lines {
		fmt.Fprintf(&content, "BT /F1 %d Tf 72 %d Td (%s) Tj ET\n", l.size, l.y, asciiPDF(l.text))
	}
	objs := []string{
		"<< /Type /Catalog /Pages 2 0 R >>",
		"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
		"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
		fmt.Sprintf("<< /Length %d >>\nstream\n%sendstream", content.Len(), content.String()),
		"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
	}
	var buf bytes.Buffer
	buf.WriteString("%PDF-1.4\n")
	offsets := make([]int, len(objs))
	for i, o := range objs {
		offsets[i] = buf.Len()
		fmt.Fprintf(&buf, "%d 0 obj\n%s\nendobj\n", i+1, o)
	}
	xref := buf.Len()
	fmt.Fprintf(&buf, "xref\n0 %d\n0000000000 65535 f \n", len(objs)+1)
	for _, off := range offsets {
		fmt.Fprintf(&buf, "%010d 00000 n \n", off)
	}
	fmt.Fprintf(&buf, "trailer\n<< /Size %d /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n", len(objs)+1, xref)
	return buf.Bytes()
}

// 5x7 bitmaps of the letters of "DEMO".
var demoGlyphs = map[rune][7]string{
	'D': {"11110", "10001", "10001", "10001", "10001", "10001", "11110"},
	'E': {"11111", "10000", "10000", "11110", "10000", "10000", "11111"},
	'M': {"10001", "11011", "10101", "10101", "10001", "10001", "10001"},
	'O': {"01110", "10001", "10001", "10001", "10001", "10001", "01110"},
}

// demoCoverPNG returns a 320x200 PNG cover with the word DEMO (design-system colours: Sage panel,
// Forest Green text, Soft Mustard border).
func demoCoverPNG() ([]byte, error) {
	const w, h, scale = 320, 200, 8
	sage := color.RGBA{0xDC, 0xE9, 0xD8, 0xFF}
	forest := color.RGBA{0x2F, 0x76, 0x53, 0xFF}
	mustard := color.RGBA{0xF2, 0xCC, 0x78, 0xFF}
	img := image.NewRGBA(image.Rect(0, 0, w, h))
	for y := 0; y < h; y++ {
		for x := 0; x < w; x++ {
			c := sage
			if x < 6 || y < 6 || x >= w-6 || y >= h-6 {
				c = mustard
			}
			img.Set(x, y, c)
		}
	}
	word := "DEMO"
	textW := len(word)*5*scale + (len(word)-1)*scale
	x0, y0 := (w-textW)/2, (h-7*scale)/2
	for i, r := range word {
		g := demoGlyphs[r]
		for row := 0; row < 7; row++ {
			for col := 0; col < 5; col++ {
				if g[row][col] != '1' {
					continue
				}
				for dy := 0; dy < scale; dy++ {
					for dx := 0; dx < scale; dx++ {
						img.Set(x0+i*6*scale+col*scale+dx, y0+row*scale+dy, forest)
					}
				}
			}
		}
	}
	var buf bytes.Buffer
	if err := png.Encode(&buf, img); err != nil {
		return nil, err
	}
	return buf.Bytes(), nil
}
