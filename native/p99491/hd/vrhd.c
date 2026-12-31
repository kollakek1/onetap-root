// SPDX-License-Identifier: GPL-2.0-only
/*
 * vrhd - minimal vivo hooks_defend kptr_restrict restore-store neutraliser.
 *
 * Runs once at module init in ring0:
 *   1. For each configured site (1..3 absolute kernel addresses), verify the
 *      current instruction word equals expect0 (fail closed, write nothing on
 *      mismatch), then call aarch64_insn_patch_text() to replace the single
 *      STR W store with STR WZR (insn0), preserving the original branch and
 *      epilogue so kprobe context never executes a mid-function ret.
 *   2. After every restore store is neutralised, write 0 to kptr_restrict in
 *      ring0 and read it back.
 *   3. Return 0 (module stays Live, no module_exit on purpose).
 *
 * No kernel headers, no module_param ABI, no VFS/file writes and no libc calls:
 * userspace pre-populates vrhd_cfg in .data inside the ELF file and resolves
 * the single external symbol aarch64_insn_patch_text via SHN_ABS before
 * loading with an empty parameter string.
 */

typedef unsigned long long u64;
typedef unsigned int u32;
typedef int s32;

extern int aarch64_insn_patch_text(void *addrs[], u32 insns[], int cnt);

#define VRHD_MAGIC 0x56485244u /* "VRHD" */
#define VRHD_MAX_SITES 3
#define VRHD_PAGE_BYTES 4096u

struct vrhd_site {
    u64 addr;
    u32 expect0;
    u32 insn0;
};

struct vrhd_config {
    u32 magic;
    u32 count;
    u64 kptr_addr;
    struct vrhd_site sites[VRHD_MAX_SITES];
};

/* Placed in .data so pre-load writes from userspace persist into module memory. */
__attribute__((section(".data"), used, aligned(8)))
volatile struct vrhd_config vrhd_cfg = {
    .magic = VRHD_MAGIC,
    .count = 0,
    .kptr_addr = 0,
    .sites = { { 0, 0, 0 }, { 0, 0, 0 }, { 0, 0, 0 } },
};

/* Required module object storage; sh_size is adjusted to sizeof(struct module)
 * of the exact target kernel by VivoRoot's binder before loading. */
__attribute__((section(".gnu.linkonce.this_module"), used, aligned(64)))
unsigned long vrhd_this_module[VRHD_PAGE_BYTES / sizeof(unsigned long)];

/* Kernel 6.1 checks for an __versions section with SHF_ALLOC even when size 0. */
__asm__(".section __versions,\"a\",@progbits\n\t.previous\n");

__attribute__((section(".modinfo"), used)) static const char vrhd_mi_license[] = "license=GPL";
__attribute__((section(".modinfo"), used)) static const char vrhd_mi_name[] = "name=vrhd";
__attribute__((section(".modinfo"), used)) static const char vrhd_mi_vermagic[] =
    "vermagic=0.0.0 SMP preempt mod_unload modversions aarch64";

#define VRHD_EINVAL (-22)
#define VRHD_EIO (-5)

int init_module(void)
{
    unsigned int i;
    unsigned int patched = 0;
    unsigned int want = vrhd_cfg.count;

    if (want < 1 || want > VRHD_MAX_SITES)
        return VRHD_EINVAL;

    for (i = 0; i < VRHD_MAX_SITES; i++) {
        u64 a;
        u32 want0;
        u32 ins;
        void *addrs[1];
        u32 insns[1];
        int rc;

        if (i >= want)
            break;
        a = vrhd_cfg.sites[i].addr;
        want0 = vrhd_cfg.sites[i].expect0;
        ins = vrhd_cfg.sites[i].insn0;
        if (!a || (a & 3ULL) || !want0 || !ins || want0 == ins)
            return VRHD_EINVAL;
        if (*(volatile u32 *)(unsigned long)a != want0) {
            /* Idempotent only if already carrying the replacement. */
            return VRHD_EINVAL;
        }
        addrs[0] = (void *)(unsigned long)a;
        insns[0] = ins;
        rc = aarch64_insn_patch_text(addrs, insns, 1);
        if (rc != 0)
            return VRHD_EIO;
        if (*(volatile u32 *)(unsigned long)a != ins)
            return VRHD_EIO;
        patched++;
    }
    if (patched != want)
        return VRHD_EINVAL;

    if (vrhd_cfg.kptr_addr) {
        volatile int *kp = (volatile int *)(unsigned long)vrhd_cfg.kptr_addr;
        int before = *kp;
        if (before < 0 || before > 2)
            return VRHD_EINVAL;
        *kp = 0;
        if (*kp != 0)
            return VRHD_EIO;
    }
    return 0;
}
