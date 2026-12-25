#include "session.h"
#include <cstdlib>
#include <utility>

namespace lsfg {
bool Session::init(ModuleSet modules, VkExtent2D extent, const char*& stage) {
    stage="prerequisites";
    if (!lsfgVkdReady() || !modules.complete() || extent.width < 128 || extent.height < 128 ||
        uint64_t(extent.width)*extent.height > 2560u*1920u) return false;     // 4x of a 480-line picture
    stage="format";
    constexpr auto format=VK_FORMAT_R8G8B8A8_UNORM;
    if (!vkd.GetPhysicalDeviceFormatProperties) return false;
    VkFormatProperties props{};
    vkd.GetPhysicalDeviceFormatProperties(device.PhysicalHandle(),format,&props);
    constexpr VkFormatFeatureFlags need=VK_FORMAT_FEATURE_STORAGE_IMAGE_BIT |
        VK_FORMAT_FEATURE_TRANSFER_SRC_BIT | VK_FORMAT_FEATURE_TRANSFER_DST_BIT |
        VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT | VK_FORMAT_FEATURE_BLIT_SRC_BIT;
    if ((props.optimalTilingFeatures & need)!=need) return false;
    size=extent;
    stage="modules";
    shaders=std::make_unique<LsfgShaders>(device,std::move(modules));
    if (!shaders->IsValid()) return false;
    stage="targets";
    for (auto& t : targets) {
        t=std::make_unique<LsfgImage>(device,size,format);
        if (!t->Valid()) return false;
    }
    if (props.optimalTilingFeatures & VK_FORMAT_FEATURE_BLIT_DST_BIT) {
        rim=std::make_unique<LsfgImage>(device,size,format);
        if (!rim->Valid()) rim.reset();
        else for (auto& b : looks) b=Buffer(device,VkDeviceSize(kBorderLines)*(size.width+size.height)*4);
    }
    stage="chain";
    // The motion is looked for at the picture's own size, above 1080p's pixel count at half of it. Dev: N64_LS_FLOW=<25-100> percent.
    const char* flow=getenv("N64_LS_FLOW");
    const int percent=flow ? atoi(flow) : 0;
    const float scale=percent>=25 && percent<=100 ? percent/100.0f : uint64_t(size.width)*size.height > 1920u*1080u ? 0.5f : 1.0f;
    chain=std::make_unique<LsfgChain>(device,*shaders,size,format,scale);
    if (!chain->Valid()) return false;
    for (unsigned n=1;n<=targets.size();++n)
        for (unsigned i=0;i<n;++i)
            chain->SetTarget(device,n,i,i,targets[i]->View());
    return true;
}

void Session::border(int l,int t,int r,int b) {
    const int w=int(size.width),h=int(size.height);
    const bool fits=rim && l>=0 && t>=0 && r>=0 && b>=0 && l+r+8<w && t+b+8<h;
    given=true;
    edge[0]=fits?l:0; edge[1]=fits?t:0; edge[2]=fits?r:0; edge[3]=fits?b:0;
}

bool Session::measure(VkCommandBuffer cmd,VkImage src,unsigned slot) {
    if (given || !rim || slot>=kSlots || !looks[slot].Mapped()) return false;
    const int w=int(size.width),h=int(size.height);
    bool changed=false;
    int m[4];
    if (taken[slot] && borderOf(static_cast<const uint8_t*>(looks[slot].Mapped()),w,h,m)) {
        watch.add(m,w,h);
        for (int i=0;i<4;++i) if (edge[i]!=watch.now[i]) { edge[i]=watch.now[i]; changed=true; }
    }
    VkBufferImageCopy c[2*kBorderLines];
    VkDeviceSize at=0;
    for (int n=0;n<2*kBorderLines;++n) {
        const bool column=n<kBorderLines;
        const int k=column ? n : n-kBorderLines;
        c[n]={};
        c[n].bufferOffset=at;
        c[n].imageSubresource={VK_IMAGE_ASPECT_COLOR_BIT,0,0,1};
        c[n].imageOffset=column ? VkOffset3D{(2*k+1)*w/(2*kBorderLines),0,0} : VkOffset3D{0,(2*k+1)*h/(2*kBorderLines),0};
        c[n].imageExtent=column ? VkExtent3D{1,size.height,1} : VkExtent3D{size.width,1,1};
        at+=VkDeviceSize(column ? h : w)*4;
    }
    vkd.CmdCopyImageToBuffer(cmd,src,VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,looks[slot].Handle(),2*kBorderLines,c);
    VkMemoryBarrier b{VK_STRUCTURE_TYPE_MEMORY_BARRIER};
    b.srcAccessMask=VK_ACCESS_TRANSFER_WRITE_BIT;
    b.dstAccessMask=VK_ACCESS_HOST_READ_BIT;
    vkd.CmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_TRANSFER_BIT,VK_PIPELINE_STAGE_HOST_BIT,0,1,&b,0,nullptr,0,nullptr);
    taken[slot]=true;
    return changed;
}

// The border as up to four copies: whole rows above and below, the rest of the columns beside.
unsigned Session::strips(VkImageCopy* out) const {
    const int w=int(size.width),h=int(size.height),mid=h-edge[1]-edge[3];
    const int at[4][4]={{0,0,w,edge[1]},{0,h-edge[3],w,edge[3]},{0,edge[1],edge[0],mid},{w-edge[2],edge[1],edge[2],mid}};
    unsigned n=0;
    for (const auto& s : at) {
        if (s[2]<=0 || s[3]<=0) continue;
        VkImageCopy c{};
        c.srcSubresource=c.dstSubresource={VK_IMAGE_ASPECT_COLOR_BIT,0,0,1};
        c.srcOffset=c.dstOffset={s[0],s[1],0};
        c.extent={uint32_t(s[2]),uint32_t(s[3]),1};
        out[n++]=c;
    }
    return n;
}

unsigned Session::input(VkCommandBuffer cmd,VkImage src,unsigned count) {
    const bool missed=planned && !shared;
    planned=0;
    if (!chain || !chain->Valid() || !cmd || !src || count>targets.size()) return 0;
    if (missed) look(cmd);                  // asked for, never made
    auto& input=chain->Input(frame);
    VkImageMemoryBarrier b{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
    b.srcQueueFamilyIndex=b.dstQueueFamilyIndex=VK_QUEUE_FAMILY_IGNORED;
    b.image=input.Handle();
    b.subresourceRange={VK_IMAGE_ASPECT_COLOR_BIT,0,1,0,1};
    b.oldLayout=input.Layout();
    b.newLayout=VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
    b.srcAccessMask=b.oldLayout==VK_IMAGE_LAYOUT_UNDEFINED ? 0 : VK_ACCESS_MEMORY_READ_BIT|VK_ACCESS_MEMORY_WRITE_BIT;
    b.dstAccessMask=VK_ACCESS_TRANSFER_WRITE_BIT;
    vkd.CmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_ALL_COMMANDS_BIT,VK_PIPELINE_STAGE_TRANSFER_BIT,
                           0,0,nullptr,0,nullptr,1,&b);
    VkImageCopy copy{};
    copy.srcSubresource=copy.dstSubresource={VK_IMAGE_ASPECT_COLOR_BIT,0,0,1};
    const int w=int(size.width),h=int(size.height),l=edge[0],t=edge[1],r=w-edge[2],e=h-edge[3];
    copy.srcOffset=copy.dstOffset={l,t,0};
    copy.extent={uint32_t(r-l),uint32_t(e-t),1};
    vkd.CmdCopyImage(cmd,src,VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,b.image,b.newLayout,1,&copy);
    VkImageCopy strip[4];
    const unsigned n=strips(strip);
    rimmed=n;
    if (n) {
        // Each part of the border from the picture's nearest row, column or corner.
        VkImageBlit carry[8];
        unsigned m=0;
        const int xs[3][4]={{0,l,l,l+1},{l,r,l,r},{r,w,r-1,r}},ys[3][4]={{0,t,t,t+1},{t,e,t,e},{e,h,e-1,e}};
        for (int y=0;y<3;++y) for (int x=0;x<3;++x) {
            if ((x==1 && y==1) || xs[x][0]==xs[x][1] || ys[y][0]==ys[y][1]) continue;
            VkImageBlit& c=carry[m++];
            c={};
            c.srcSubresource=c.dstSubresource={VK_IMAGE_ASPECT_COLOR_BIT,0,0,1};
            c.dstOffsets[0]={xs[x][0],ys[y][0],0}; c.dstOffsets[1]={xs[x][1],ys[y][1],1};
            c.srcOffsets[0]={xs[x][2],ys[y][2],0}; c.srcOffsets[1]={xs[x][3],ys[y][3],1};
        }
        vkd.CmdBlitImage(cmd,src,VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,b.image,b.newLayout,m,carry,VK_FILTER_NEAREST);
        VkImageMemoryBarrier k=b;
        k.image=rim->Handle();
        k.oldLayout=VK_IMAGE_LAYOUT_UNDEFINED;
        k.srcAccessMask=0;
        vkd.CmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_ALL_COMMANDS_BIT,VK_PIPELINE_STAGE_TRANSFER_BIT,0,0,nullptr,0,nullptr,1,&k);
        vkd.CmdCopyImage(cmd,src,VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,k.image,k.newLayout,n,strip);
        k.oldLayout=k.newLayout;
        k.newLayout=VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL;
        k.srcAccessMask=VK_ACCESS_TRANSFER_WRITE_BIT;
        k.dstAccessMask=VK_ACCESS_TRANSFER_READ_BIT;
        vkd.CmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_TRANSFER_BIT,VK_PIPELINE_STAGE_TRANSFER_BIT,0,0,nullptr,0,nullptr,1,&k);
    }
    b.oldLayout=b.newLayout;
    b.newLayout=VK_IMAGE_LAYOUT_GENERAL;
    b.srcAccessMask=VK_ACCESS_TRANSFER_WRITE_BIT;
    b.dstAccessMask=VK_ACCESS_SHADER_READ_BIT;
    vkd.CmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_TRANSFER_BIT,VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
                           0,0,nullptr,0,nullptr,1,&b);
    input.SetLayout(b.newLayout);
    pair=frame++;
    made=0;
    shared=false;
    // A game between 30 and 60 pictures a second (GoldenEye) leaves most pairs unfilled. They still go into the motion search's history:
    // without that it compared with pictures from several swaps ago, and hands doubled and edges tore. Not in a long stretch at 60.
    idle=count ? 0 : idle+1;
    if (idle>16) known=0;
    else {
        if (known>=2) planned=count;
        ++known;
        if (!planned) look(cmd);
    }
    return planned;
}

void Session::look(VkCommandBuffer cmd) {
    vkd.CmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_ALL_COMMANDS_BIT,VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
                           0,0,nullptr,0,nullptr,0,nullptr);
    chain->DispatchHistory(cmd,pair);
}

void Session::make(VkCommandBuffer cmd,unsigned i) {
    if (i>=planned || made>>i&1) return;
    made|=1u<<i;
    // Prior output reads must finish before any target is recycled on this queue.
    vkd.CmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_ALL_COMMANDS_BIT,VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
                           0,0,nullptr,0,nullptr,0,nullptr);
    if (!shared) chain->DispatchShared(cmd,pair);
    shared=true;
    chain->DispatchGeneration(cmd,pair,planned,i,i,targets[i]->Handle(),size);
    if (!rimmed) return;
    VkImageCopy strip[4];
    const unsigned n=strips(strip);
    VkMemoryBarrier b{VK_STRUCTURE_TYPE_MEMORY_BARRIER};
    b.srcAccessMask=VK_ACCESS_SHADER_WRITE_BIT;
    b.dstAccessMask=VK_ACCESS_TRANSFER_WRITE_BIT;
    vkd.CmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,VK_PIPELINE_STAGE_TRANSFER_BIT,0,1,&b,0,nullptr,0,nullptr);
    vkd.CmdCopyImage(cmd,rim->Handle(),VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,targets[i]->Handle(),VK_IMAGE_LAYOUT_GENERAL,n,strip);
    b.srcAccessMask=VK_ACCESS_TRANSFER_WRITE_BIT;
    b.dstAccessMask=VK_ACCESS_MEMORY_READ_BIT|VK_ACCESS_MEMORY_WRITE_BIT;
    vkd.CmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_TRANSFER_BIT,VK_PIPELINE_STAGE_ALL_COMMANDS_BIT,0,1,&b,0,nullptr,0,nullptr);
}
}
