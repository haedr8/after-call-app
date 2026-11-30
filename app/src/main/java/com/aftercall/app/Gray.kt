package com.aftercall.app

// تحويل الصورة الملوّنة إلى تدرّج رمادي قبل قراءة الأرقام.
//
// الطريقة المعتادة تحسب «الإضاءة»، وهي تعمى عن حالة حقيقية: لونان
// مختلفان تماماً للعين لكن إضاءتهما متقاربة (أحمر غامق على أخضر
// غامق مثلاً) يصيران رمادياً واحداً، فيختفي الرقم.
//
// الحل: نحسب الاتجاه الذي تتباين فيه ألوان الصورة أكثر ما يمكن،
// ونسقط عليه. في الصور العادية (أسود على أبيض) يطابق هذا الإضاءة
// تقريباً، وفي اللافتات الملوّنة يكشف ما تخفيه الإضاءة.
object Gray {

    // الإضاءة المعتادة
    fun luma(px: IntArray): IntArray {
        val g = IntArray(px.size)
        for (i in px.indices) {
            val p = px[i]
            g[i] = (77 * ((p shr 16) and 255) + 150 * ((p shr 8) and 255) + 29 * (p and 255)) shr 8
        }
        return g
    }

    // الإسقاط على اتجاه أكبر تباين لوني
    fun principal(px: IntArray): IntArray {
        if (px.isEmpty()) return IntArray(0)

        // عيّنة تكفي لحساب الاتجاه بلا مرور كامل على الصور الكبيرة
        val step = (px.size / 40_000).coerceAtLeast(1)

        var n = 0L
        var sr = 0.0; var sg = 0.0; var sb = 0.0
        var i = 0
        while (i < px.size) {
            val p = px[i]
            sr += (p shr 16) and 255
            sg += (p shr 8) and 255
            sb += p and 255
            n++
            i += step
        }
        if (n == 0L) return luma(px)
        val mr = sr / n; val mg = sg / n; val mb = sb / n

        var crr = 0.0; var cgg = 0.0; var cbb = 0.0
        var crg = 0.0; var crb = 0.0; var cgb = 0.0
        i = 0
        while (i < px.size) {
            val p = px[i]
            val dr = ((p shr 16) and 255) - mr
            val dg = ((p shr 8) and 255) - mg
            val db = (p and 255) - mb
            crr += dr * dr; cgg += dg * dg; cbb += db * db
            crg += dr * dg; crb += dr * db; cgb += dg * db
            i += step
        }

        // صورة بلا تباين يُذكر: لا فائدة من الإسقاط
        if (crr + cgg + cbb < 1.0) return luma(px)

        // أكبر متجه ذاتي بتكرار القوة
        var vr = 1.0; var vg = 1.0; var vb = 1.0
        repeat(24) {
            val nr = crr * vr + crg * vg + crb * vb
            val ng = crg * vr + cgg * vg + cgb * vb
            val nb = crb * vr + cgb * vg + cbb * vb
            val len = Math.sqrt(nr * nr + ng * ng + nb * nb)
            if (len < 1e-9) return luma(px)
            vr = nr / len; vg = ng / len; vb = nb / len
        }

        // نُبقي الاتجاه متّسقاً: الأفتح إضاءةً يبقى الأفتح، حتى لا
        // تنقلب الصورة عشوائياً بين لقطة وأخرى
        if (77 * vr + 150 * vg + 29 * vb < 0) {
            vr = -vr; vg = -vg; vb = -vb
        }

        // الإسقاط ثم التمديد على المدى الكامل
        val proj = DoubleArray(px.size)
        var lo = Double.MAX_VALUE
        var hi = -Double.MAX_VALUE
        for (k in px.indices) {
            val p = px[k]
            val v = vr * ((p shr 16) and 255) + vg * ((p shr 8) and 255) + vb * (p and 255)
            proj[k] = v
            if (v < lo) lo = v
            if (v > hi) hi = v
        }
        if (hi - lo < 1e-6) return luma(px)
        val scale = 255.0 / (hi - lo)
        val g = IntArray(px.size)
        for (k in px.indices) {
            g[k] = ((proj[k] - lo) * scale).toInt().coerceIn(0, 255)
        }
        return g
    }
}
